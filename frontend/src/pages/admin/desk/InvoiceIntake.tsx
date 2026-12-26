import { useEffect, useMemo, useRef, useState } from 'react';
import { Camera, Eye, FileText, Plus, ScanText, ShieldAlert, Sparkles, Trash2, X } from 'lucide-react';
import { toast } from 'sonner';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ColDef } from 'ag-grid-community';
import { AdminDataGrid } from '@/components/admin/AdminDataGrid';
import { type RowAction } from '@/components/admin/RowActionsCell';
import { BulkUploadDialog } from '@/components/admin/BulkUploadDialog';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import BarcodeScanner from '@/components/site/BarcodeScanner';
import BarcodeImageButton from '@/components/site/BarcodeImageButton';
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
import InvoiceRegistry from '@/pages/admin/desk/InvoiceRegistry';
import InvoiceRecordDialog from '@/pages/admin/desk/InvoiceRecordDialog';
import DuplicateInvoiceDialog from '@/pages/admin/desk/DuplicateInvoiceDialog';
import { REGISTRY_STATUS_LABEL, duplicateText } from '@/config/productsDesk';
import type { InvoiceDuplicate, InvoiceInput, InvoiceSource, PurchaseInvoice } from '@/types/productsDesk';

interface EditLine {
  key: number; isbn: string; hsn: string; title: string; author: string; publisher: string; quantity: string; mrp: string;
  disc: string; rate: string; net: string; genre: string; cover: string;
  matchedTitle?: string | null; matchedStock?: number | null; matchedSources?: number | null; matched?: boolean;
}
interface Draft {
  id: number | null; supplierId: string; billNumber: string; billDate: string; sourceType: InvoiceSource; notes: string;
  distributorName: string; publisherName: string; aiExtracted: boolean; lines: EditLine[];
  /** The bill already added to stock that this one matches on (supplier, invoice number): blocks the commit. */
  duplicate: InvoiceDuplicate | null;
}

let seq = 1;
const newLine = (p: Partial<EditLine> = {}): EditLine => ({ key: seq++, isbn: '', hsn: '', title: '', author: '', publisher: '', quantity: '1', mrp: '', disc: '', rate: '', net: '', genre: 'BESTSELLERS', cover: '', ...p });
const blankDraft = (): Draft => ({ id: null, supplierId: '', billNumber: '', billDate: '', sourceType: 'TEXT', notes: '', distributorName: '', publisherName: '', aiExtracted: false, lines: [], duplicate: null });
const numStr = (n?: number | null) => (n == null ? '' : String(n));
const fromInvoice = (inv: PurchaseInvoice): Draft => ({
  id: inv.id, supplierId: inv.supplierId == null ? '' : String(inv.supplierId), billNumber: inv.billNumber ?? '', billDate: inv.billDate ?? '',
  sourceType: inv.sourceType ?? 'TEXT', notes: inv.notes ?? '', distributorName: inv.distributorName ?? '', publisherName: inv.publisherName ?? '',
  aiExtracted: !!inv.aiExtracted, duplicate: inv.duplicateOf ?? null,
  lines: (inv.lines ?? []).map((l) => newLine({
    isbn: l.isbn13 ?? '', hsn: l.hsnCode ?? '', title: l.title ?? '', author: l.author ?? '', publisher: l.publisher ?? '', quantity: String(l.quantity),
    mrp: numStr(l.mrpRupees), disc: numStr(l.discountPercent), rate: numStr(l.unitNetRate), net: numStr(l.netValue),
    genre: l.genre ?? 'BESTSELLERS', cover: l.coverImageUrl ?? '', matchedTitle: l.matchedTitle, matchedStock: l.matchedStock,
    matchedSources: l.matchedSourceCount, matched: l.matchedBookId != null,
  })),
});
const today = () => new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
const STATUS_LABEL = { DRAFT: 'Waiting to verify', COMMITTED: 'In catalogue', DISCARDED: 'Discarded' } as const;
const DECIMAL = /^\d*(\.\d{0,2})?$/;
const AI_MAX_BYTES = 10 * 1024 * 1024;

/**
 * Batch bill intake: capture a distributor bill, let Gemini read it into lines (or paste text / upload a sheet / scan),
 * verify every line side by side with the bill, add it all to the catalogue in one tap. Zero-Stock Master: a bill
 * never adds copies. New titles start at 0 copies, "Seeded / Pending audit", and existing titles keep their count;
 * live stock starts on the Verify shelf tab. On commit each line's publisher and the bill's distributor are added to
 * (or updated in) that ISBN's list of sources.
 */
export default function InvoiceIntake() {
  const qc = useQueryClient();
  const { data: invoices } = useQuery({ queryKey: ['purchase-invoices'], queryFn: productsDeskService.invoices });
  const { data: suppliers } = useQuery({ queryKey: ['suppliers'], queryFn: productsDeskService.suppliers });
  const { data: ai } = useQuery({ queryKey: ['invoice-ai-status'], queryFn: productsDeskService.invoiceAiStatus, staleTime: 5 * 60_000 });
  const [draft, setDraft] = useState<Draft>(blankDraft);
  const [doc, setDoc] = useState<{ url: string; kind: 'image' | 'pdf'; name: string; file: File } | null>(null);
  const [paste, setPaste] = useState('');
  const [scan, setScan] = useState(false);
  const [enriching, setEnriching] = useState(false);
  const [confirmCommit, setConfirmCommit] = useState(false);
  const [discard, setDiscard] = useState<PurchaseInvoice | null>(null);
  const [dupOpen, setDupOpen] = useState(false);
  const [record, setRecord] = useState<number | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  // Revoke the previous object URL whenever the preview changes or the screen unmounts.
  useEffect(() => () => { if (doc) URL.revokeObjectURL(doc.url); }, [doc]);
  const refresh = () => {
    qc.invalidateQueries({ queryKey: ['purchase-invoices'] });
    qc.invalidateQueries({ queryKey: ['desk-status'] });
    qc.invalidateQueries({ queryKey: ['invoice-registry'] });
  };
  /** Shows the duplicate warning straight away when the saved / read bill matches one already in stock. */
  const takeInvoice = (inv: PurchaseInvoice) => {
    setDraft(fromInvoice(inv));
    if (inv.duplicateOf) setDupOpen(true);
  };
  // Changing who the bill is from or its number re-opens the question: the server re-checks on blur / save / commit.
  const setHeader = (p: Partial<Draft>) => setDraft((d) => ({ ...d, ...p, duplicate: null }));
  const checkDup = async () => {
    if (!draft.billNumber.trim()) return;
    const r = await productsDeskService.checkInvoice({
      billNumber: draft.billNumber.trim(), supplierId: draft.supplierId ? Number(draft.supplierId) : null,
      distributorName: draft.distributorName.trim() || null, invoiceId: draft.id,
    });
    if (r.duplicate) { setDraft((d) => ({ ...d, duplicate: r.duplicate })); setDupOpen(true); }
  };
  const setLines = (fn: (ls: EditLine[]) => EditLine[]) => setDraft((d) => ({ ...d, lines: fn(d.lines) }));
  const patchLine = (key: number, p: Partial<EditLine>) => setLines((ls) => ls.map((l) => (l.key === key ? { ...l, ...p, ...(p.isbn !== undefined ? { matched: undefined, matchedTitle: undefined, matchedStock: undefined, matchedSources: undefined } : {}) } : l)));

  const onFile = (f: File | undefined) => {
    if (!f) return;
    if (f.size > 15 * 1024 * 1024) { toast.warning('That file is over 15 MB. Take a smaller photo or export the PDF again.'); return; }
    const kind = f.type === 'application/pdf' || f.name.toLowerCase().endsWith('.pdf') ? 'pdf' : f.type.startsWith('image/') ? 'image' : null;
    if (!kind) { toast.warning('Choose a photo of the bill or a PDF. Spreadsheets go through “Upload bill sheet”.'); return; }
    setDoc({ url: URL.createObjectURL(f), kind, name: f.name, file: f });
    setDraft((d) => ({ ...d, sourceType: kind === 'pdf' ? 'PDF' : 'PHOTO' }));
  };

  // Gemini: photo/PDF -> JSON -> a saved draft bill with every line filled in and new titles enriched.
  const readBill = useMutation({
    mutationFn: () => productsDeskService.extractInvoice((doc as NonNullable<typeof doc>).file, draft.supplierId ? Number(draft.supplierId) : null),
    onSuccess: (inv) => {
      takeInvoice(inv);
      refresh();
      if (inv.duplicateOf) return;
      toast.success(`Gemini read ${inv.lineCount} line${inv.lineCount === 1 ? '' : 's'} (${inv.totalCopies} copies, ${inv.newBooks} new title${inv.newBooks === 1 ? '' : 's'}). Check them against the bill.`);
    },
  });
  const aiTooBig = !!doc && doc.file.size > AI_MAX_BYTES;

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
    const e = { isbn: false, qty: false, title: false, author: false, mrp: false, disc: false, rate: false, net: false };
    if (!l.isbn.trim() && !l.title.trim()) e.isbn = true;
    if (l.isbn.trim() && !isValidIsbn(l.isbn)) e.isbn = true;
    if (!(Number.isInteger(q) && q >= 1 && q <= 500)) e.qty = true;
    if (mrp != null && !(Number.isInteger(mrp) && mrp >= 0 && mrp <= 200000)) e.mrp = true;
    if (l.disc.trim() && !(DECIMAL.test(l.disc.trim()) && Number(l.disc) >= 0 && Number(l.disc) <= 100)) e.disc = true;
    if (l.rate.trim() && !(DECIMAL.test(l.rate.trim()) && Number(l.rate) >= 0 && Number(l.rate) <= 200000)) e.rate = true;
    if (l.net.trim() && !(DECIMAL.test(l.net.trim()) && Number(l.net) >= 0 && Number(l.net) <= 100000000)) e.net = true;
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
  if (draft.distributorName.trim().length > 120) headerErrs.push('Distributor name: up to 120 characters.');
  if (draft.publisherName.trim().length > 120) headerErrs.push('Publisher name: up to 120 characters.');
  if (draft.notes.length > 280) headerErrs.push('Notes: up to 280 characters.');
  const saveMsgs: string[] = [...headerErrs];
  if (draft.lines.length === 0) saveMsgs.push('Add at least one line (read the bill with Gemini, paste text, scan, or add a row).');
  lineErrs.forEach((e, i) => {
    if (e.isbn) saveMsgs.push(`Line ${i + 1}: needs a valid ISBN (or at least a title).`);
    if (e.qty) saveMsgs.push(`Line ${i + 1}: quantity must be 1-500.`);
    if (e.mrp) saveMsgs.push(`Line ${i + 1}: MRP must be a whole number up to 2,00,000.`);
    if (e.disc) saveMsgs.push(`Line ${i + 1}: discount must be 0-100%.`);
    if (e.rate) saveMsgs.push(`Line ${i + 1}: net rate per copy must be ₹0 to ₹2,00,000 (up to 2 decimals).`);
    if (e.net) saveMsgs.push(`Line ${i + 1}: net value must be a positive amount (up to 2 decimals).`);
  });
  const commitMsgs: string[] = [];
  commitErrs.forEach((e, i) => {
    if (lineErrs[i].isbn || lineErrs[i].qty || lineErrs[i].mrp) return;
    if (e.isbn) commitMsgs.push(`Line ${i + 1}: an ISBN is needed to add it to the catalogue.`);
    if (e.title || e.author || e.mrp) commitMsgs.push(`Line ${i + 1}: a new book needs title, author and MRP.`);
  });
  const canSave = saveMsgs.length === 0;
  if (draft.duplicate) commitMsgs.unshift(duplicateText(draft.duplicate));
  const canCommit = canSave && commitMsgs.length === 0;
  const showErrs = draft.lines.length > 0 || headerErrs.length > 0;

  const dec = (s: string) => (s.trim() ? Number(s) : null);
  const body = (): InvoiceInput => ({
    supplierId: draft.supplierId ? Number(draft.supplierId) : null, billNumber: draft.billNumber.trim() || null, billDate: draft.billDate || null,
    distributorName: draft.distributorName.trim(), publisherName: draft.publisherName.trim(),
    sourceType: draft.sourceType, notes: draft.notes.trim() || null,
    lines: draft.lines.map((l) => ({
      isbn: l.isbn.trim() || null, hsnCode: l.hsn.trim() || null, title: l.title.trim() || null, author: l.author.trim() || null,
      publisher: l.publisher.trim() || null, quantity: Number(l.quantity), mrpRupees: l.mrp.trim() ? Number(l.mrp) : null,
      discountPercent: dec(l.disc), unitNetRate: dec(l.rate), netValue: dec(l.net), genre: l.genre, coverImageUrl: l.cover.trim() || null,
    })),
  });
  const keepMeta = (inv: PurchaseInvoice) => {
    setDraft((d) => ({ ...fromInvoice(inv), aiExtracted: inv.aiExtracted ?? d.aiExtracted }));
    if (inv.duplicateOf) setDupOpen(true);
  };
  const persist = () => (draft.id == null ? productsDeskService.createInvoice(body()) : productsDeskService.updateInvoice(draft.id, body()));
  const save = useMutation({
    mutationFn: () => withToast(persist(), 'Bill saved. Check the matches below.'),
    onSuccess: (inv) => { keepMeta(inv); refresh(); },
  });
  const commit = useMutation({
    mutationFn: async () => {
      const saved = await persist();
      keepMeta(saved);
      // The registry found this bill already in stock: stop here, the warning is open.
      if (saved.duplicateOf) return null;
      return productsDeskService.commitInvoice(saved.id);
    },
    onSuccess: (inv) => {
      if (!inv) { setConfirmCommit(false); refresh(); return; }
      toast.success(`${inv.lineCount} lines in the catalogue (${inv.newBooks} new, pending shelf audit). No stock added: verify counts on the Verify shelf tab.`);
      setConfirmCommit(false); setDraft(blankDraft()); setDoc(null);
      refresh();
      qc.invalidateQueries({ queryKey: ['admin-books'] }); qc.invalidateQueries({ queryKey: ['supplier-links'] }); qc.invalidateQueries({ queryKey: ['desk-summary'] });
      qc.invalidateQueries({ queryKey: ['book-sources'] });
    },
    onError: () => {
      setConfirmCommit(false); refresh();
      // A 409 from the duplicate blocker: reload the bill so the warning shows what it matches.
      if (draft.id != null) void productsDeskService.invoice(draft.id).then((inv) => { if (inv.status === 'DRAFT') keepMeta(inv); });
    },
  });
  const open = useMutation({ mutationFn: (id: number) => productsDeskService.invoice(id), onSuccess: (inv) => { takeInvoice(inv); setDoc(null); } });
  const drop = useMutation({
    mutationFn: (id: number) => withToast(productsDeskService.discardInvoice(id), 'Bill discarded'),
    onSuccess: (inv) => { setDiscard(null); setDupOpen(false); if (draft.id === inv.id) { setDraft(blankDraft()); setDoc(null); } refresh(); },
  });

  const totalCopies = draft.lines.reduce((s, l) => s + (Number(l.quantity) || 0), 0);
  const totalValue = draft.lines.reduce((s, l) => s + (Number(l.quantity) || 0) * (Number(l.mrp) || 0), 0);
  const netLines = draft.lines.filter((l) => l.net.trim() && !Number.isNaN(Number(l.net)));
  const netTotal = netLines.reduce((s, l) => s + Number(l.net), 0);
  const bad = 'border-destructive focus-visible:ring-destructive';

  const cols: ColDef<PurchaseInvoice>[] = [
    { field: 'createdAt', headerName: 'Taken in', width: 170, valueFormatter: (p) => (p.value ? new Date(p.value as string).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }) : '') },
    { field: 'supplierName', headerName: 'Supplier', flex: 1, minWidth: 170, valueFormatter: (p) => p.value || p.data?.distributorName || 'Not set' },
    { field: 'publisherName', headerName: 'Publisher', width: 170, valueFormatter: (p) => p.value || 'Per line' },
    { field: 'billNumber', headerName: 'Bill no.', width: 120 },
    { field: 'lineCount', headerName: 'Lines', width: 90 },
    { field: 'totalCopies', headerName: 'Copies', width: 100 },
    { field: 'newBooks', headerName: 'New books', width: 110 },
    { field: 'netValueTotal', headerName: 'Net value', width: 130, valueFormatter: (p) => (p.value == null ? '' : inr(Math.round(Number(p.value)))) },
    { field: 'aiExtracted', headerName: 'Read by', width: 110, valueFormatter: (p) => (p.value ? 'Gemini' : 'Hand') },
    { field: 'status', headerName: 'Status', width: 160, valueFormatter: (p) => STATUS_LABEL[p.value as keyof typeof STATUS_LABEL] ?? '' },
    { field: 'registryStatus', headerName: 'Registry', width: 150, valueFormatter: (p) => (p.value ? REGISTRY_STATUS_LABEL[p.value as keyof typeof REGISTRY_STATUS_LABEL] : 'No bill no.') },
  ];
  const actions: RowAction<PurchaseInvoice>[] = [
    { label: 'Open to verify', icon: FileText, onClick: (i) => open.mutate(i.id), hidden: (i) => i.status !== 'DRAFT' },
    { label: 'View record', icon: Eye, onClick: (i) => setRecord(i.id), hidden: (i) => i.status === 'DRAFT' },
    { label: 'Discard', icon: Trash2, danger: true, onClick: (i) => setDiscard(i), hidden: (i) => i.status !== 'DRAFT' },
  ];

  return (
    <div className="space-y-8">
      <section className="space-y-3" aria-labelledby="ii-capture">
        <h2 id="ii-capture" className="text-lg font-semibold">1. Capture the bill</h2>
        <p className="text-muted-foreground">Snap the IBD (or any GST / computer) bill, or open its PDF, then tap “Read bill with Gemini”: invoice number, date, the distributor and publisher headers and every line (ISBN, title, author, publisher, qty, MRP, discount, net rate, net value) come in for you to check. You can still paste the bill text, upload the distributor’s Excel/CSV, or scan the books’ barcodes.</p>
        <div className="flex flex-wrap gap-2">
          <input ref={fileRef} type="file" accept="image/*,application/pdf" className="sr-only" id="ii-file" tabIndex={-1} aria-hidden="true" onChange={(e) => { onFile(e.target.files?.[0]); e.target.value = ''; }} />
          <Button variant="outline" onClick={() => fileRef.current?.click()}><Camera size={18} className="mr-2" />Photo or PDF of bill</Button>
          {doc && (
            <Button disabled={!ai?.configured || aiTooBig || readBill.isPending} onClick={() => readBill.mutate()}>
              <ScanText size={18} className="mr-2" />{readBill.isPending ? 'Gemini is reading the bill…' : 'Read bill with Gemini'}
            </Button>
          )}
          <Button variant={scan ? 'default' : 'outline'} aria-pressed={scan} onClick={() => setScan((s) => !s)}><Camera size={18} className="mr-2" />{scan ? 'Stop scanning' : 'Scan books'}</Button>
          <BarcodeImageButton onDetect={onScan} />
          <BulkUploadDialog title="Upload bill sheet" columns={['isbn', 'title', 'author', 'publisher', 'quantity', 'mrp', 'discount', 'rate', 'net', 'hsn', 'genre']} sampleRow={['9781847941831', 'Atomic Habits', 'James Clear', 'Random House', '5', '799', '35', '519.35', '2596.75', '4901', 'SELF_HELP']} templateName="bill-lines-template.csv" onUpload={(file) => productsDeskService.bulkInvoiceLines(file).then((r) => { refresh(); return r; })} />
        </div>
        {doc && ai && !ai.configured && (
          <p className="rounded border bg-secondary p-3 text-sm">Bill reading with Gemini is switched off on this server. Add <code>GEMINI_API_KEY</code> to the server’s <code>.env</code> and restart to turn it on. Meanwhile, paste the bill text below.</p>
        )}
        {aiTooBig && <p className="text-sm text-muted-foreground">This file is over 10 MB, too big for Gemini. Take a closer photo or a smaller PDF.</p>}
        {readBill.isPending && <p role="status" className="text-sm text-muted-foreground">Reading every line and looking up covers for new titles. This takes up to a minute for a long bill.</p>}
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
        {draft.aiExtracted && (
          <p className="rounded border bg-secondary p-3 text-sm">Read by Gemini{draft.distributorName ? ` from ${draft.distributorName}` : ''}{draft.publisherName ? ` (publisher: ${draft.publisherName})` : ''}. Check every line against the bill before adding it to the catalogue: quantities, rates and MRPs come straight from the photo.</p>
        )}
        {draft.duplicate && (
          <div className="flex flex-wrap items-center justify-between gap-3 rounded border border-amber-500/60 bg-amber-500/10 p-3 text-sm">
            <p className="flex items-start gap-2"><ShieldAlert size={18} aria-hidden="true" className="mt-0.5 shrink-0" /><span>{duplicateText(draft.duplicate)}</span></p>
            <Button size="sm" variant="outline" onClick={() => setDupOpen(true)}>Review duplicate</Button>
          </div>
        )}
        {showErrs && (saveMsgs.length > 0 || commitMsgs.length > 0) && (
          <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{[...saveMsgs, ...commitMsgs].slice(0, 10).map((m) => <li key={m}>{m}</li>)}</ul></div>
        )}
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <div><Label htmlFor="ii-sup">Supplier</Label><select id="ii-sup" className="h-10 w-full rounded-md border bg-background px-2" value={draft.supplierId} onChange={(e) => setHeader({ supplierId: e.target.value })} onBlur={() => void checkDup()}>
            <option value="">Not set</option>{(suppliers ?? []).map((s) => <option key={s.id} value={s.id}>{s.supplierName}</option>)}</select></div>
          <div><Label htmlFor="ii-dist">Distributor (as printed)</Label><Input id="ii-dist" maxLength={120} value={draft.distributorName} onChange={(e) => setHeader({ distributorName: e.target.value })} onBlur={() => void checkDup()} /></div>
          <div><Label htmlFor="ii-pub">Publisher in bill header (optional)</Label><Input id="ii-pub" maxLength={120} placeholder="Used for lines with no publisher" value={draft.publisherName} onChange={(e) => setDraft({ ...draft, publisherName: e.target.value })} /></div>
          <div><Label htmlFor="ii-no">Invoice / bill number</Label><Input id="ii-no" value={draft.billNumber} maxLength={40} aria-describedby="ii-no-hint" onChange={(e) => setHeader({ billNumber: e.target.value })} onBlur={() => void checkDup()} className={draft.duplicate ? bad : ''} />
            <p id="ii-no-hint" className="mt-1 text-xs text-muted-foreground">Checked against every bill already added to stock from this supplier.</p></div>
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
                            {l.matched === true && <p className="text-[hsl(var(--evergreen))]">In catalogue: {l.matchedTitle}{l.matchedStock != null ? ` (${l.matchedStock} on hand)` : ''}. Shelf count stays as it is{l.matchedSources ? `; ${l.matchedSources} publisher/distributor source${l.matchedSources === 1 ? '' : 's'} on file, this bill’s is added or updated` : ''}.</p>}
                            {l.matched === false && <p className="text-muted-foreground">New book: created with these details at 0 copies, pending a shelf audit.</p>}
                            {l.matched === undefined && <p className="text-muted-foreground">Not checked yet. Save to see whether it is already in the catalogue (new books need title, author and MRP).</p>}
                          </div>
                        </div>
                        <Button size="icon" variant="ghost" aria-label={`Remove line ${i + 1}`} onClick={() => setLines((ls) => ls.filter((x) => x.key !== l.key))}><Trash2 size={16} /></Button>
                      </div>
                      <div className="grid gap-2 sm:grid-cols-6">
                        <div className="sm:col-span-2"><Label htmlFor={`ii-isbn-${l.key}`}>ISBN</Label><Input id={`ii-isbn-${l.key}`} inputMode="numeric" value={l.isbn} onChange={(ev) => patchLine(l.key, { isbn: ev.target.value })} className={le.isbn || (e.isbn && l.isbn.trim() === '') ? bad : ''} /></div>
                        <div><Label htmlFor={`ii-q-${l.key}`}>Qty</Label><Input id={`ii-q-${l.key}`} inputMode="numeric" value={l.quantity} onChange={(ev) => patchLine(l.key, { quantity: ev.target.value.replace(/\D/g, '') })} className={le.qty ? bad : ''} /></div>
                        <div><Label htmlFor={`ii-m-${l.key}`}>MRP ₹</Label><Input id={`ii-m-${l.key}`} inputMode="numeric" value={l.mrp} onChange={(ev) => patchLine(l.key, { mrp: ev.target.value.replace(/\D/g, '') })} className={e.mrp ? bad : ''} /></div>
                        <div><Label htmlFor={`ii-d-${l.key}`}>Disc %</Label><Input id={`ii-d-${l.key}`} inputMode="decimal" value={l.disc} onChange={(ev) => patchLine(l.key, { disc: ev.target.value.replace(/[^\d.]/g, '') })} className={le.disc ? bad : ''} /></div>
                        <div><Label htmlFor={`ii-r-${l.key}`}>Rate ₹</Label><Input id={`ii-r-${l.key}`} inputMode="decimal" value={l.rate} onChange={(ev) => patchLine(l.key, { rate: ev.target.value.replace(/[^\d.]/g, '') })} className={le.rate ? bad : ''} /></div>
                        <div className="sm:col-span-4"><Label htmlFor={`ii-t-${l.key}`}>Title</Label><Input id={`ii-t-${l.key}`} maxLength={200} value={l.title} onChange={(ev) => patchLine(l.key, { title: ev.target.value })} className={e.title ? bad : ''} /></div>
                        <div className="sm:col-span-2"><Label htmlFor={`ii-n-${l.key}`}>Net ₹ (row)</Label><Input id={`ii-n-${l.key}`} inputMode="decimal" value={l.net} onChange={(ev) => patchLine(l.key, { net: ev.target.value.replace(/[^\d.]/g, '') })} className={le.net ? bad : ''} /></div>
                        <div className="sm:col-span-2"><Label htmlFor={`ii-a-${l.key}`}>Author</Label><Input id={`ii-a-${l.key}`} maxLength={120} value={l.author} onChange={(ev) => patchLine(l.key, { author: ev.target.value })} className={e.author ? bad : ''} /></div>
                        <div className="sm:col-span-3"><Label htmlFor={`ii-p-${l.key}`}>Publisher</Label><Input id={`ii-p-${l.key}`} maxLength={120} placeholder={draft.publisherName || undefined} value={l.publisher} onChange={(ev) => patchLine(l.key, { publisher: ev.target.value })} /></div>
                        <div><Label htmlFor={`ii-h-${l.key}`}>HSN</Label><Input id={`ii-h-${l.key}`} inputMode="numeric" maxLength={12} value={l.hsn} onChange={(ev) => patchLine(l.key, { hsn: ev.target.value })} /></div>
                        <div className="sm:col-span-3"><Label htmlFor={`ii-g-${l.key}`}>Genre</Label><select id={`ii-g-${l.key}`} className="h-10 w-full rounded-md border bg-background px-2" value={l.genre} onChange={(ev) => patchLine(l.key, { genre: ev.target.value })}>{BOOK_GENRES.map((g) => <option key={g} value={g}>{prettyEnum(g)}</option>)}</select></div>
                      </div>
                    </li>
                  );
                })}
              </ol>
            )}
            {draft.lines.length > 0 && (
              <div className="flex flex-wrap items-center justify-between gap-3 rounded border bg-secondary p-3">
                <p><span className="font-semibold">{draft.lines.length}</span> lines · <span className="font-semibold">{totalCopies}</span> copies · MRP value <span className="font-semibold">{inr(totalValue)}</span>
                  {netLines.length > 0 && <> · Net payable <span className="font-semibold">{inr(Math.round(netTotal))}</span></>}</p>
                <div className="flex flex-wrap gap-2">
                  <Button variant="outline" disabled={!canSave || save.isPending} onClick={() => save.mutate()}>{save.isPending ? 'Saving…' : 'Save and check matches'}</Button>
                  <Button disabled={!canCommit || commit.isPending} onClick={() => setConfirmCommit(true)}>Add all to catalogue</Button>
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

      <InvoiceRegistry onViewBill={setRecord} />

      <details className="rounded border bg-card p-4">
        <summary className="cursor-pointer font-semibold">Receive one book at a time (scan and add copies)</summary>
        <div className="pt-4"><ReceiveStock /></div>
      </details>

      <ConfirmDialog open={confirmCommit} onOpenChange={setConfirmCommit} title="Add this bill to the catalogue?"
        description={<>{draft.lines.length} lines go into the master catalogue with their ISBN, title, author, publisher, MRP, trade discount and net cost. No copies are added to stock: new titles start at 0 copies as “Seeded / Pending audit” (MRP as their price, cover art fetched where missing), and titles already in the catalogue keep their current count. The {totalCopies} billed copies go live only when you count them on the Verify shelf tab. Each ISBN’s publisher and this bill’s distributor are added to its list of sources (the first source of a new book becomes its preferred distributor).</>}
        confirmLabel="Add to catalogue" pendingLabel="Adding…" pending={commit.isPending} onConfirm={() => commit.mutate()} />
      <DuplicateInvoiceDialog open={dupOpen && !!draft.duplicate} duplicate={draft.duplicate}
        onOpenChange={setDupOpen}
        onViewOriginal={(id) => { setDupOpen(false); setRecord(id); }}
        dismissing={drop.isPending}
        onDismiss={() => {
          if (draft.id != null) drop.mutate(draft.id);
          else { setDupOpen(false); setDraft(blankDraft()); setDoc(null); }
        }}
        onFixNumber={() => { setDupOpen(false); document.getElementById('ii-no')?.focus(); }} />
      <InvoiceRecordDialog invoiceId={record} onClose={() => setRecord(null)} />
      <ConfirmDialog open={discard != null} onOpenChange={() => setDiscard(null)} title="Discard this bill?" description="Nothing has been added to the catalogue from it. You can capture it again later."
        confirmLabel="Discard" pendingLabel="Discarding…" pending={drop.isPending} destructive onConfirm={() => discard && drop.mutate(discard.id)} />
    </div>
  );
}

