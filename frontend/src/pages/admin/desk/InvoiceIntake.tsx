import { useEffect, useMemo, useRef, useState } from 'react';
import { Camera, FileText, Plus, Sparkles, Trash2, X } from 'lucide-react';
import { toast } from 'sonner';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ColDef } from 'ag-grid-community';
import { AdminDataGrid } from '@/components/admin/AdminDataGrid';
import { type RowAction } from '@/components/admin/RowActionsCell';
import { BulkUploadDialog } from '@/components/admin/BulkUploadDialog';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import BarcodeScanner from '@/components/site/BarcodeScanner';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { withToast } from '@/lib/apiToast';
import { inr } from '@/lib/format';
import { isValidIsbn, toIsbn13 } from '@/lib/isbn';
import { parseInvoiceText } from '@/lib/invoiceText';
import { lookupIsbn } from '@/lib/bookLookup';
import { BOOK_GENRES, prettyEnum } from '@/config/productsDesk';
import { productsDeskService } from '@/services/productsDeskService';
import ReceiveStock from '@/pages/admin/desk/ReceiveStock';
import type { InvoiceInput, InvoiceSource, PurchaseInvoice } from '@/types/productsDesk';

interface EditLine {
  key: number; isbn: string; hsn: string; title: string; author: string; quantity: string; mrp: string; genre: string; cover: string;
  matchedTitle?: string | null; matchedStock?: number | null; matched?: boolean;
}
interface Draft { id: number | null; supplierId: string; billNumber: string; billDate: string; sourceType: InvoiceSource; notes: string; lines: EditLine[] }

let seq = 1;
const newLine = (p: Partial<EditLine> = {}): EditLine => ({ key: seq++, isbn: '', hsn: '', title: '', author: '', quantity: '1', mrp: '', genre: 'BESTSELLERS', cover: '', ...p });
const blankDraft = (): Draft => ({ id: null, supplierId: '', billNumber: '', billDate: '', sourceType: 'TEXT', notes: '', lines: [] });
const fromInvoice = (inv: PurchaseInvoice): Draft => ({
  id: inv.id, supplierId: inv.supplierId == null ? '' : String(inv.supplierId), billNumber: inv.billNumber ?? '', billDate: inv.billDate ?? '',
  sourceType: inv.sourceType ?? 'TEXT', notes: inv.notes ?? '',
  lines: (inv.lines ?? []).map((l) => newLine({
    isbn: l.isbn13 ?? '', hsn: l.hsnCode ?? '', title: l.title ?? '', author: l.author ?? '', quantity: String(l.quantity), mrp: l.mrpRupees == null ? '' : String(l.mrpRupees),
    genre: l.genre ?? 'BESTSELLERS', cover: l.coverImageUrl ?? '', matchedTitle: l.matchedTitle, matchedStock: l.matchedStock, matched: l.matchedBookId != null,
  })),
});
const today = () => new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
const STATUS_LABEL = { DRAFT: 'Waiting to verify', COMMITTED: 'Added to stock', DISCARDED: 'Discarded' } as const;

/** Batch bill intake: capture a distributor bill, verify every line side by side with the bill, add it all to stock in one tap. */
export default function InvoiceIntake() {
  const qc = useQueryClient();
  const { data: invoices } = useQuery({ queryKey: ['purchase-invoices'], queryFn: productsDeskService.invoices });
  const { data: suppliers } = useQuery({ queryKey: ['suppliers'], queryFn: productsDeskService.suppliers });
  const [draft, setDraft] = useState<Draft>(blankDraft);
  const [doc, setDoc] = useState<{ url: string; kind: 'image' | 'pdf'; name: string } | null>(null);
  const [paste, setPaste] = useState('');
  const [scan, setScan] = useState(false);
  const [enriching, setEnriching] = useState(false);
  const [confirmCommit, setConfirmCommit] = useState(false);
  const [discard, setDiscard] = useState<PurchaseInvoice | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  // Revoke the previous object URL whenever the preview changes or the screen unmounts.
  useEffect(() => () => { if (doc) URL.revokeObjectURL(doc.url); }, [doc]);
  const refresh = () => {
    qc.invalidateQueries({ queryKey: ['purchase-invoices'] });
    qc.invalidateQueries({ queryKey: ['desk-status'] });
  };
  const setLines = (fn: (ls: EditLine[]) => EditLine[]) => setDraft((d) => ({ ...d, lines: fn(d.lines) }));
  const patchLine = (key: number, p: Partial<EditLine>) => setLines((ls) => ls.map((l) => (l.key === key ? { ...l, ...p, ...(p.isbn !== undefined ? { matched: undefined, matchedTitle: undefined, matchedStock: undefined } : {}) } : l)));

  const onFile = (f: File | undefined) => {
    if (!f) return;
    if (f.size > 15 * 1024 * 1024) { toast.warning('That file is over 15 MB. Take a smaller photo or export the PDF again.'); return; }
    const kind = f.type === 'application/pdf' ? 'pdf' : f.type.startsWith('image/') ? 'image' : null;
    if (!kind) { toast.warning('Choose a photo of the bill or a PDF. Spreadsheets go through “Upload bill sheet”.'); return; }
    setDoc({ url: URL.createObjectURL(f), kind, name: f.name });
    setDraft((d) => ({ ...d, sourceType: kind === 'pdf' ? 'PDF' : 'PHOTO' }));
  };

  const readText = () => {
    const found = parseInvoiceText(paste);
    if (found.length === 0) { toast.warning('No lines with an ISBN were found in that text.'); return; }
    setLines((ls) => [...ls, ...found.map((p) => newLine({ isbn: p.isbn, hsn: p.hsn, title: p.title, quantity: String(p.quantity), mrp: p.mrp == null ? '' : String(p.mrp) }))]);
    if (!doc) setDraft((d) => ({ ...d, sourceType: 'TEXT' }));
    setPaste('');
    toast.success(`${found.length} line${found.length === 1 ? '' : 's'} read from the bill`);
  };

  const onScan = (code: string) => {
    const isbn = toIsbn13(code);
    if (!isbn) { toast.message(`${code} is not a book ISBN`); return; }
    setLines((ls) => {
      const hit = ls.find((l) => toIsbn13(l.isbn) === isbn);
      if (hit) return ls.map((l) => (l === hit ? { ...l, quantity: String((Number(l.quantity) || 0) + 1) } : l));
      return [...ls, newLine({ isbn })];
    });
    if (!doc) setDraft((d) => ({ ...d, sourceType: 'SCAN' }));
  };

  const enrich = async () => {
    const todo = draft.lines.filter((l) => isValidIsbn(l.isbn) && (!l.title.trim() || !l.author.trim() || !l.cover));
    if (todo.length === 0) { toast.message('Every line already has a title, author and cover.'); return; }
    setEnriching(true);
    let filled = 0;
    for (const l of todo) {
      const isbn = toIsbn13(l.isbn);
      if (!isbn) continue;
      const m = await lookupIsbn(isbn);
      if (!m) continue;
      filled++;
      setLines((ls) => ls.map((x) => (x.key !== l.key ? x : {
        ...x,
        title: x.title.trim() ? x.title : (m.title ?? '').slice(0, 200),
        author: x.author.trim() ? x.author : (m.author ?? '').slice(0, 120),
        cover: x.cover || (m.coverUrl ?? '').slice(0, 500),
      })));
    }
    setEnriching(false);
    toast.success(`Details found for ${filled} of ${todo.length} books`);
  };

  // Validation: draft rules (save) and stock rules (commit) mirror the server.
  const lineErrs = useMemo(() => draft.lines.map((l) => {
    const q = Number(l.quantity);
    const mrp = l.mrp.trim() ? Number(l.mrp) : null;
    const e = { isbn: false, qty: false, title: false, author: false, mrp: false };
    if (!l.isbn.trim() && !l.title.trim()) e.isbn = true;
    if (l.isbn.trim() && !isValidIsbn(l.isbn)) e.isbn = true;
    if (!(Number.isInteger(q) && q >= 1 && q <= 500)) e.qty = true;
    if (mrp != null && !(Number.isInteger(mrp) && mrp >= 0 && mrp <= 200000)) e.mrp = true;
    return e;
  }), [draft.lines]);
  const commitErrs = useMemo(() => draft.lines.map((l, i) => {
    const e = { ...lineErrs[i] };
    if (!isValidIsbn(l.isbn)) e.isbn = true;
    // Lines the catalogue check marked as new books need full details (the server re-checks unsaved lines).
    if (l.matched === false) {
      if (!l.title.trim()) e.title = true;
      if (!l.author.trim()) e.author = true;
      const mrp = Number(l.mrp);
      if (!(Number.isInteger(mrp) && mrp >= 1 && mrp <= 200000)) e.mrp = true;
    }
    return e;
  }), [draft.lines, lineErrs]);
  const headerErrs: string[] = [];
  if (draft.billNumber.length > 40) headerErrs.push('Bill number: up to 40 characters.');
  if (draft.billDate && draft.billDate > today()) headerErrs.push('Bill date cannot be in the future.');
  if (draft.notes.length > 280) headerErrs.push('Notes: up to 280 characters.');
  const saveMsgs: string[] = [...headerErrs];
  if (draft.lines.length === 0) saveMsgs.push('Add at least one line (read the bill text, scan, or add a row).');
  lineErrs.forEach((e, i) => {
    if (e.isbn) saveMsgs.push(`Line ${i + 1}: needs a valid ISBN (or at least a title).`);
    if (e.qty) saveMsgs.push(`Line ${i + 1}: quantity must be 1-500.`);
    if (e.mrp) saveMsgs.push(`Line ${i + 1}: MRP must be a whole number up to 2,00,000.`);
  });
  const commitMsgs: string[] = [];
  commitErrs.forEach((e, i) => {
    if (lineErrs[i].isbn || lineErrs[i].qty || lineErrs[i].mrp) return;
    if (e.isbn) commitMsgs.push(`Line ${i + 1}: an ISBN is needed to add stock.`);
    if (e.title || e.author || e.mrp) commitMsgs.push(`Line ${i + 1}: a new book needs title, author and MRP.`);
  });
  const canSave = saveMsgs.length === 0;
  const canCommit = canSave && commitMsgs.length === 0;
  const showErrs = draft.lines.length > 0 || headerErrs.length > 0;

  const body = (): InvoiceInput => ({
    supplierId: draft.supplierId ? Number(draft.supplierId) : null, billNumber: draft.billNumber.trim() || null, billDate: draft.billDate || null,
    sourceType: draft.sourceType, notes: draft.notes.trim() || null,
    lines: draft.lines.map((l) => ({ isbn: l.isbn.trim() || null, hsnCode: l.hsn.trim() || null, title: l.title.trim() || null, author: l.author.trim() || null, quantity: Number(l.quantity), mrpRupees: l.mrp.trim() ? Number(l.mrp) : null, genre: l.genre, coverImageUrl: l.cover.trim() || null })),
  });
  const persist = () => (draft.id == null ? productsDeskService.createInvoice(body()) : productsDeskService.updateInvoice(draft.id, body()));
  const save = useMutation({
    mutationFn: () => withToast(persist(), 'Bill saved. Check the matches below.'),
    onSuccess: (inv) => { setDraft(fromInvoice(inv)); refresh(); },
  });
  const commit = useMutation({
    mutationFn: async () => {
      const saved = await persist();
      setDraft(fromInvoice(saved));
      return productsDeskService.commitInvoice(saved.id);
    },
    onSuccess: (inv) => {
      toast.success(`Added ${inv.totalCopies} copies from ${inv.lineCount} lines (${inv.newBooks} new books)`);
      setConfirmCommit(false); setDraft(blankDraft()); setDoc(null);
      refresh();
      qc.invalidateQueries({ queryKey: ['admin-books'] }); qc.invalidateQueries({ queryKey: ['supplier-links'] }); qc.invalidateQueries({ queryKey: ['desk-summary'] });
    },
    onError: () => { setConfirmCommit(false); refresh(); },
  });
  const open = useMutation({ mutationFn: (id: number) => productsDeskService.invoice(id), onSuccess: (inv) => { setDraft(fromInvoice(inv)); setDoc(null); } });
  const drop = useMutation({
    mutationFn: (id: number) => withToast(productsDeskService.discardInvoice(id), 'Bill discarded'),
    onSuccess: (inv) => { setDiscard(null); if (draft.id === inv.id) setDraft(blankDraft()); refresh(); },
  });

  const totalCopies = draft.lines.reduce((s, l) => s + (Number(l.quantity) || 0), 0);
  const totalValue = draft.lines.reduce((s, l) => s + (Number(l.quantity) || 0) * (Number(l.mrp) || 0), 0);
  const bad = 'border-destructive focus-visible:ring-destructive';

  const cols: ColDef<PurchaseInvoice>[] = [
    { field: 'createdAt', headerName: 'Taken in', width: 170, valueFormatter: (p) => (p.value ? new Date(p.value as string).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : '') },
    { field: 'supplierName', headerName: 'Supplier', flex: 1, minWidth: 170, valueFormatter: (p) => p.value || 'Not set' },
    { field: 'billNumber', headerName: 'Bill no.', width: 120 },
    { field: 'lineCount', headerName: 'Lines', width: 90 },
    { field: 'totalCopies', headerName: 'Copies', width: 100 },
    { field: 'newBooks', headerName: 'New books', width: 110 },
    { field: 'status', headerName: 'Status', width: 160, valueFormatter: (p) => STATUS_LABEL[p.value as keyof typeof STATUS_LABEL] ?? '' },
  ];
  const actions: RowAction<PurchaseInvoice>[] = [
    { label: 'Open to verify', icon: FileText, onClick: (i) => open.mutate(i.id), hidden: (i) => i.status !== 'DRAFT' },
    { label: 'Discard', icon: Trash2, danger: true, onClick: (i) => setDiscard(i), hidden: (i) => i.status !== 'DRAFT' },
  ];

  return (
    <div className="space-y-8">
      <section className="space-y-3" aria-labelledby="ii-capture">
        <h2 id="ii-capture" className="text-lg font-semibold">1. Capture the bill</h2>
        <p className="text-muted-foreground">Snap the GST or computer bill, or open its PDF, to keep it beside you while you check. Then read the lines in: paste the bill text (on Android, Google Lens “Copy text” on the photo works well), upload the distributor’s Excel/CSV, or scan the books’ barcodes.</p>
        <div className="flex flex-wrap gap-2">
          <input ref={fileRef} type="file" accept="image/*,application/pdf" className="sr-only" id="ii-file" tabIndex={-1} aria-hidden="true" onChange={(e) => { onFile(e.target.files?.[0]); e.target.value = ''; }} />
          <Button variant="outline" onClick={() => fileRef.current?.click()}><Camera size={18} className="mr-2" />Photo or PDF of bill</Button>
          <Button variant={scan ? 'default' : 'outline'} aria-pressed={scan} onClick={() => setScan((s) => !s)}><Camera size={18} className="mr-2" />{scan ? 'Stop scanning' : 'Scan books'}</Button>
          <BulkUploadDialog title="Upload bill sheet" columns={['isbn', 'title', 'author', 'quantity', 'mrp', 'hsn', 'genre']} sampleRow={['9781847941831', 'Atomic Habits', 'James Clear', '5', '799', '4901', 'SELF_HELP']} templateName="bill-lines-template.csv" onUpload={(file) => productsDeskService.bulkInvoiceLines(file).then((r) => { refresh(); return r; })} />
        </div>
        {scan && <div className="max-w-md"><BarcodeScanner onDetect={onScan} /></div>}
        <div className="space-y-2"><Label htmlFor="ii-paste">Bill text</Label>
          <Textarea id="ii-paste" rows={4} value={paste} placeholder={'1  Atomic Habits  9781847941831  4901  5  799.00  3995.00'} onChange={(e) => setPaste(e.target.value)} />
          <Button variant="outline" disabled={!paste.trim()} onClick={readText}>Read lines from text</Button></div>
      </section>

      <section className="space-y-3" aria-labelledby="ii-verify">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 id="ii-verify" className="text-lg font-semibold">2. Verify {draft.id != null ? `(saved bill #${draft.id})` : ''}</h2>
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" disabled={enriching || draft.lines.length === 0} onClick={() => void enrich()}><Sparkles size={18} className="mr-2" />{enriching ? 'Looking up…' : 'Fill details from ISBN'}</Button>
            <Button variant="outline" onClick={() => setLines((ls) => [...ls, newLine()])}><Plus size={18} className="mr-2" />Add row</Button>
            {(draft.lines.length > 0 || draft.id != null) && <Button variant="ghost" onClick={() => { setDraft(blankDraft()); setDoc(null); }}><X size={18} className="mr-2" />Clear</Button>}
          </div>
        </div>
        {showErrs && (saveMsgs.length > 0 || commitMsgs.length > 0) && (
          <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{[...saveMsgs, ...commitMsgs].slice(0, 10).map((m) => <li key={m}>{m}</li>)}</ul></div>
        )}
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div><Label htmlFor="ii-sup">Supplier</Label><select id="ii-sup" className="h-10 w-full rounded-md border bg-background px-2" value={draft.supplierId} onChange={(e) => setDraft({ ...draft, supplierId: e.target.value })}>
            <option value="">Not set</option>{(suppliers ?? []).map((s) => <option key={s.id} value={s.id}>{s.supplierName}</option>)}</select></div>
          <div><Label htmlFor="ii-no">Bill number</Label><Input id="ii-no" value={draft.billNumber} maxLength={40} onChange={(e) => setDraft({ ...draft, billNumber: e.target.value })} /></div>
          <div><Label htmlFor="ii-date">Bill date</Label><Input id="ii-date" type="date" max={today()} value={draft.billDate} onChange={(e) => setDraft({ ...draft, billDate: e.target.value })} className={draft.billDate > today() ? bad : ''} /></div>
          <div><Label htmlFor="ii-notes">Notes</Label><Input id="ii-notes" value={draft.notes} maxLength={280} onChange={(e) => setDraft({ ...draft, notes: e.target.value })} /></div>
        </div>

        <div className={doc ? 'grid gap-4 lg:grid-cols-2' : ''}>
          {doc && (
            <figure className="space-y-2 lg:sticky lg:top-0 lg:self-start">
              <figcaption className="flex items-center justify-between text-sm text-muted-foreground"><span className="truncate">{doc.name}</span><Button size="sm" variant="ghost" onClick={() => setDoc(null)}>Hide</Button></figcaption>
              {doc.kind === 'image'
                ? <img src={doc.url} alt="Photo of the distributor bill" className="max-h-[70vh] w-full rounded border object-contain" />
                : <iframe src={doc.url} title="Distributor bill PDF" className="h-[70vh] w-full rounded border" />}
            </figure>
          )}
          <div className="min-w-0 space-y-3">
            {draft.lines.length === 0 ? <p className="rounded border border-dashed p-6 text-center text-muted-foreground">No lines yet.</p> : (
              <ol className="space-y-3">
                {draft.lines.map((l, i) => {
                  const e = commitErrs[i];
                  const le = lineErrs[i];
                  return (
                    <li key={l.key} className="rounded border bg-card p-3">
                      <div className="mb-2 flex items-start justify-between gap-2">
                        <div className="flex min-w-0 items-center gap-3">
                          {l.cover ? <img src={l.cover} alt="" className="h-14 w-10 shrink-0 rounded object-cover" /> : <span aria-hidden="true" className="h-14 w-10 shrink-0 rounded bg-muted" />}
                          <div className="min-w-0 text-sm">
                            <p className="font-medium">Line {i + 1}</p>
                            {l.matched === true && <p className="text-[hsl(var(--evergreen))]">In catalogue: {l.matchedTitle}{l.matchedStock != null ? ` (${l.matchedStock} on hand)` : ''}. Copies get added.</p>}
                            {l.matched === false && <p className="text-muted-foreground">New book: will be created with these details.</p>}
                            {l.matched === undefined && <p className="text-muted-foreground">Not checked yet. Save to see whether it is already in the catalogue (new books need title, author and MRP).</p>}
                          </div>
                        </div>
                        <Button size="icon" variant="ghost" aria-label={`Remove line ${i + 1}`} onClick={() => setLines((ls) => ls.filter((x) => x.key !== l.key))}><Trash2 size={16} /></Button>
                      </div>
                      <div className="grid gap-2 sm:grid-cols-6">
                        <div className="sm:col-span-2"><Label htmlFor={`ii-isbn-${l.key}`}>ISBN</Label><Input id={`ii-isbn-${l.key}`} inputMode="numeric" value={l.isbn} onChange={(ev) => patchLine(l.key, { isbn: ev.target.value })} className={le.isbn || (e.isbn && l.isbn.trim() === '') ? bad : ''} /></div>
                        <div><Label htmlFor={`ii-q-${l.key}`}>Qty</Label><Input id={`ii-q-${l.key}`} inputMode="numeric" value={l.quantity} onChange={(ev) => patchLine(l.key, { quantity: ev.target.value.replace(/\D/g, '') })} className={le.qty ? bad : ''} /></div>
                        <div><Label htmlFor={`ii-m-${l.key}`}>MRP ₹</Label><Input id={`ii-m-${l.key}`} inputMode="numeric" value={l.mrp} onChange={(ev) => patchLine(l.key, { mrp: ev.target.value.replace(/\D/g, '') })} className={e.mrp ? bad : ''} /></div>
                        <div><Label htmlFor={`ii-h-${l.key}`}>HSN</Label><Input id={`ii-h-${l.key}`} inputMode="numeric" maxLength={12} value={l.hsn} onChange={(ev) => patchLine(l.key, { hsn: ev.target.value })} /></div>
                        <div><Label htmlFor={`ii-g-${l.key}`}>Genre</Label><select id={`ii-g-${l.key}`} className="h-10 w-full rounded-md border bg-background px-2" value={l.genre} onChange={(ev) => patchLine(l.key, { genre: ev.target.value })}>{BOOK_GENRES.map((g) => <option key={g} value={g}>{prettyEnum(g)}</option>)}</select></div>
                        <div className="sm:col-span-4"><Label htmlFor={`ii-t-${l.key}`}>Title</Label><Input id={`ii-t-${l.key}`} maxLength={200} value={l.title} onChange={(ev) => patchLine(l.key, { title: ev.target.value })} className={e.title ? bad : ''} /></div>
                        <div className="sm:col-span-2"><Label htmlFor={`ii-a-${l.key}`}>Author</Label><Input id={`ii-a-${l.key}`} maxLength={120} value={l.author} onChange={(ev) => patchLine(l.key, { author: ev.target.value })} className={e.author ? bad : ''} /></div>
                      </div>
                    </li>
                  );
                })}
              </ol>
            )}
            {draft.lines.length > 0 && (
              <div className="flex flex-wrap items-center justify-between gap-3 rounded border bg-secondary p-3">
                <p><span className="font-semibold">{draft.lines.length}</span> lines · <span className="font-semibold">{totalCopies}</span> copies · MRP value <span className="font-semibold">{inr(totalValue)}</span></p>
                <div className="flex flex-wrap gap-2">
                  <Button variant="outline" disabled={!canSave || save.isPending} onClick={() => save.mutate()}>{save.isPending ? 'Saving…' : 'Save and check matches'}</Button>
                  <Button disabled={!canCommit || commit.isPending} onClick={() => setConfirmCommit(true)}>Add all to stock</Button>
                </div>
              </div>
            )}
          </div>
        </div>
      </section>

      <section className="space-y-3" aria-labelledby="ii-bills">
        <h2 id="ii-bills" className="text-lg font-semibold">Bills</h2>
        <AdminDataGrid<PurchaseInvoice> rowData={invoices ?? []} columnDefs={cols} actions={actions} emptyMessage="No bills taken in yet." height="360px" />
      </section>

      <details className="rounded border bg-card p-4">
        <summary className="cursor-pointer font-semibold">Receive one book at a time (scan and add copies)</summary>
        <div className="pt-4"><ReceiveStock /></div>
      </details>

      <ConfirmDialog open={confirmCommit} onOpenChange={setConfirmCommit} title="Add this bill to stock?"
        description={<>{totalCopies} copies across {draft.lines.length} lines go into stock now. Books not yet in the catalogue are created on the shelf with the MRP as their price.</>}
        confirmLabel="Add to stock" pendingLabel="Adding…" pending={commit.isPending} onConfirm={() => commit.mutate()} />
      <ConfirmDialog open={discard != null} onOpenChange={() => setDiscard(null)} title="Discard this bill?" description="Nothing has been added to stock from it. You can capture it again later."
        confirmLabel="Discard" pendingLabel="Discarding…" pending={drop.isPending} destructive onConfirm={() => discard && drop.mutate(discard.id)} />
    </div>
  );
}
