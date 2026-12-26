import { useMemo, useState } from 'react';
import { BookCopy, Pencil, Trash2, Truck } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ColDef } from 'ag-grid-community';
import { AdminDataGrid } from '@/components/admin/AdminDataGrid';
import { type RowAction } from '@/components/admin/RowActionsCell';
import { BulkUploadDialog } from '@/components/admin/BulkUploadDialog';
import { StepperSheet, type WizardStep } from '@/components/admin/StepperSheet';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from '@/components/ui/sheet';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { Textarea } from '@/components/ui/textarea';
import { Button } from '@/components/ui/button';
import { withToast } from '@/lib/apiToast';
import { isValidIsbn, toIsbn13 } from '@/lib/isbn';
import { BOOK_FORMATS, BOOK_GENRES, prettyEnum } from '@/config/productsDesk';
import { siteService, type UpsertBook } from '@/services/siteService';
import { productsDeskService } from '@/services/productsDeskService';
import { BookSourcesSheet, SourceBadges, sourceLabel } from '@/pages/admin/desk/BookSources';
import type { BookSource } from '@/types/productsDesk';
import type { ShelfStatus, SiteBook } from '@/types/site';
import '@/types/siteStock';

type Body = UpsertBook & { stockTracked: boolean; stockOnHand: number; lowStockThreshold: number };
type Row = SiteBook & { supplierId: number | null; supplierName: string; sources: BookSource[]; sourceText: string };
type Filter = 'ALL' | 'PENDING' | 'LOW' | 'OUT' | 'NO_SUPPLIER' | 'MULTI';

const STATUSES: ShelfStatus[] = ['ON_SHELF', 'CAN_SOURCE', 'OUT_OF_PRINT'];
const STATUS_LABEL: Record<ShelfStatus, string> = { ON_SHELF: 'On the shelf', CAN_SOURCE: 'Can be sourced', OUT_OF_PRINT: 'Out of print' };
const AVAIL_LABEL = { IN_STOCK: 'In stock', LOW: 'Low', OUT: 'Out of stock', UNTRACKED: 'Not counted' } as const;

interface F {
  id: number | null; title: string; author: string; isbn13: string; genre: string; format: string; price: string; mrp: string;
  shelfStatus: ShelfStatus; shelfLocation: string; staffNote: string; coverImageUrl: string; featured: boolean; active: boolean; demo: boolean;
  stockTracked: boolean; stock: string; low: string; supplierId: string;
}
const blank: F = { id: null, title: '', author: '', isbn13: '', genre: 'BESTSELLERS', format: 'PAPERBACK', price: '', mrp: '', shelfStatus: 'ON_SHELF', shelfLocation: '', staffNote: '', coverImageUrl: '', featured: false, active: true, demo: false, stockTracked: true, stock: '0', low: '2', supplierId: '' };
const toForm = (b: Row): F => ({
  id: b.id, title: b.title, author: b.author, isbn13: b.isbn13 ?? '', genre: b.genre, format: b.format, price: String(b.priceRupees), mrp: String(b.mrpRupees ?? ''),
  shelfStatus: b.shelfStatus, shelfLocation: b.shelfLocation ?? '', staffNote: b.staffNote ?? '', coverImageUrl: b.coverImageUrl ?? '', featured: b.featured, active: b.active, demo: b.demo,
  stockTracked: !!b.stockTracked, stock: String(b.stockOnHand ?? 0), low: String(b.lowStockThreshold ?? 2), supplierId: b.supplierId == null ? '' : String(b.supplierId),
});

/**
 * Live stock matrix: the whole catalogue with stock counts, prices, genre, every publisher/distributor the ISBN has
 * come from (preferred starred), the restock supplier and low/out flags, plus add/edit.
 */
export default function StockMatrix() {
  const qc = useQueryClient();
  const { data: books } = useQuery({ queryKey: ['admin-books'], queryFn: siteService.adminBooks });
  const { data: suppliers } = useQuery({ queryKey: ['suppliers'], queryFn: productsDeskService.suppliers });
  const { data: links } = useQuery({ queryKey: ['supplier-links'], queryFn: productsDeskService.assignments });
  const { data: allSources } = useQuery({ queryKey: ['book-sources', 'all'], queryFn: () => productsDeskService.bookSources() });
  const refresh = () => {
    qc.invalidateQueries({ queryKey: ['admin-books'] });
    qc.invalidateQueries({ queryKey: ['supplier-links'] });
    qc.invalidateQueries({ queryKey: ['suppliers'] });
    qc.invalidateQueries({ queryKey: ['book-sources'] });
    qc.invalidateQueries({ queryKey: ['restock-orders'] });
    qc.invalidateQueries({ queryKey: ['desk-status'] });
    qc.invalidateQueries({ queryKey: ['desk-summary'] });
  };
  const [filter, setFilter] = useState<Filter>('ALL');
  const [form, setForm] = useState<F | null>(null);
  const [del, setDel] = useState<Row | null>(null);
  const [assign, setAssign] = useState<{ book: Row; supplierId: string } | null>(null);
  const [sourcesOf, setSourcesOf] = useState<Row | null>(null);
  const patch = (p: Partial<F>) => setForm((f) => (f ? { ...f, ...p } : f));

  const rows: Row[] = useMemo(() => {
    const bySupplier = new Map((suppliers ?? []).map((s) => [s.id, s.supplierName]));
    const linkOf = new Map((links ?? []).map((l) => [l.bookId, l.supplierId]));
    const srcOf = new Map<number, BookSource[]>();
    for (const s of allSources ?? []) srcOf.set(s.bookId, [...(srcOf.get(s.bookId) ?? []), s]);
    return (books ?? []).map((b) => {
      const sid = linkOf.get(b.id) ?? null;
      const sources = srcOf.get(b.id) ?? [];
      return {
        ...b, supplierId: sid, supplierName: sid == null ? '' : bySupplier.get(sid) ?? '',
        sources, sourceText: sources.map(sourceLabel).join(' | '),
      };
    });
  }, [books, suppliers, links, allSources]);
  const match = (r: Row, f: Filter) => (f === 'PENDING' ? !!r.pendingAudit : f === 'LOW' ? r.availability === 'LOW' && !r.pendingAudit
    : f === 'OUT' ? r.availability === 'OUT' && !r.pendingAudit
    : f === 'NO_SUPPLIER' ? r.supplierId == null : f === 'MULTI' ? r.sources.length > 1 : true);
  const shown = rows.filter((r) => match(r, filter));
  const count = (f: Filter) => rows.filter((r) => match(r, f)).length;

  const save = useMutation({
    mutationFn: async (f: F) => {
      const body: Body = {
        title: f.title.trim(), author: f.author.trim(), isbn13: f.isbn13.trim() ? toIsbn13(f.isbn13) : null, genre: f.genre, format: f.format,
        priceRupees: Number(f.price), mrpRupees: f.mrp.trim() ? Number(f.mrp) : null, shelfStatus: f.shelfStatus, shelfLocation: f.shelfLocation.trim() || null,
        staffNote: f.staffNote.trim() || null, coverImageUrl: f.coverImageUrl.trim() || null, featured: f.featured, active: f.active, demo: f.demo,
        stockTracked: f.stockTracked, stockOnHand: Number(f.stock), lowStockThreshold: Number(f.low),
      };
      const saved = await (f.id == null ? siteService.createBook(body) : siteService.updateBook(f.id, body));
      const before = rows.find((r) => r.id === saved.id)?.supplierId ?? null;
      const after = f.supplierId ? Number(f.supplierId) : null;
      if (before !== after) await productsDeskService.assign([saved.id], after);
      return saved;
    },
    onSuccess: () => { setForm(null); refresh(); },
  });
  const runSave = (f: F) => withToast(save.mutateAsync(f), 'Book saved').catch(() => undefined);
  const remove = useMutation({ mutationFn: (id: number) => withToast(siteService.deleteBook(id), 'Book deleted'), onSuccess: () => { setDel(null); refresh(); } });
  const shelf = useMutation({ mutationFn: ({ id, s }: { id: number; s: ShelfStatus }) => withToast(siteService.setShelfStatus(id, s), 'Shelf status updated'), onSuccess: refresh });
  const link = useMutation({
    mutationFn: ({ id, sid }: { id: number; sid: number | null }) => withToast(productsDeskService.assign([id], sid), 'Supplier saved'),
    onSuccess: () => { setAssign(null); refresh(); },
  });

  const price = Number(form?.price);
  const mrp = form?.mrp.trim() ? Number(form.mrp) : null;
  const stock = Number(form?.stock);
  const low = Number(form?.low);
  const errs: string[] = [];
  if (form) {
    if (!form.title.trim()) errs.push('Title is required.');
    if (!form.author.trim()) errs.push('Author is required.');
    if (!(price >= 1 && price <= 200000)) errs.push('Price must be between ₹1 and ₹2,00,000.');
    if (mrp != null && !(mrp >= price)) errs.push('MRP cannot be below the price.');
    if (form.isbn13.trim() && !isValidIsbn(form.isbn13)) errs.push('ISBN must be a valid 10 or 13 digit ISBN.');
    if (form.staffNote.length > 280) errs.push('Shelf-talker note: up to 280 characters.');
    if (!(Number.isInteger(stock) && stock >= 0 && stock <= 100000)) errs.push('Copies on hand must be a whole number from 0 to 100000.');
    if (!(Number.isInteger(low) && low >= 0 && low <= 1000)) errs.push('Low-stock level must be from 0 to 1000.');
  }
  const bad = 'border-destructive focus-visible:ring-destructive';
  const errBar = errs.length > 0 && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errs.map((e) => <li key={e}>{e}</li>)}</ul></div>;
  const sel = (id: string, v: string, on: (s: string) => void, opts: { value: string; label: string }[]) => (
    <select id={id} className="h-10 w-full rounded-md border bg-background px-2" value={v} onChange={(e) => on(e.target.value)}>{opts.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}</select>
  );
  const enumOpts = (xs: string[]) => xs.map((x) => ({ value: x, label: prettyEnum(x) }));
  const supplierOpts = [{ value: '', label: 'No supplier yet' }, ...(suppliers ?? []).map((s) => ({ value: String(s.id), label: s.supplierName + (s.marketArea ? ` (${s.marketArea})` : '') }))];

  const steps: WizardStep[] = form ? [
    { id: 'details', title: 'Details', description: 'Title, author, ISBN', error: !form.title.trim() || !form.author.trim() || (!!form.isbn13.trim() && !isValidIsbn(form.isbn13)), complete: !!form.title.trim() && !!form.author.trim(), content: (<div className="space-y-4">{errBar}
      <div><Label htmlFor="sm-title">Title</Label><Input id="sm-title" value={form.title} onChange={(e) => patch({ title: e.target.value })} className={!form.title.trim() ? bad : ''} /></div>
      <div><Label htmlFor="sm-author">Author</Label><Input id="sm-author" value={form.author} onChange={(e) => patch({ author: e.target.value })} className={!form.author.trim() ? bad : ''} /></div>
      <div><Label htmlFor="sm-isbn">ISBN (optional)</Label><Input id="sm-isbn" inputMode="numeric" value={form.isbn13} onChange={(e) => patch({ isbn13: e.target.value })} className={form.isbn13.trim() && !isValidIsbn(form.isbn13) ? bad : ''} /></div>
      <div className="grid grid-cols-2 gap-3"><div><Label htmlFor="sm-genre">Genre</Label>{sel('sm-genre', form.genre, (genre) => patch({ genre }), enumOpts(BOOK_GENRES))}</div><div><Label htmlFor="sm-format">Format</Label>{sel('sm-format', form.format, (format) => patch({ format }), enumOpts(BOOK_FORMATS))}</div></div></div>) },
    { id: 'price', title: 'Price & shelf', description: 'Price, MRP, status', error: !(price >= 1) || (mrp != null && !(mrp >= price)), complete: price >= 1, content: (<div className="space-y-4">{errBar}
      <div className="grid grid-cols-2 gap-3"><div><Label htmlFor="sm-price">Price (₹)</Label><Input id="sm-price" inputMode="numeric" value={form.price} onChange={(e) => patch({ price: e.target.value })} className={!(price >= 1) ? bad : ''} /></div>
        <div><Label htmlFor="sm-mrp">MRP (₹, optional)</Label><Input id="sm-mrp" inputMode="numeric" value={form.mrp} onChange={(e) => patch({ mrp: e.target.value })} className={mrp != null && !(mrp >= price) ? bad : ''} /></div></div>
      <div><Label htmlFor="sm-shelf">Shelf status</Label>{sel('sm-shelf', form.shelfStatus, (s) => patch({ shelfStatus: s as ShelfStatus }), STATUSES.map((s) => ({ value: s, label: STATUS_LABEL[s] })))}</div>
      <div><Label htmlFor="sm-loc">Shelf location (e.g. Front corridor rack, Manga stack)</Label><Input id="sm-loc" value={form.shelfLocation} maxLength={80} onChange={(e) => patch({ shelfLocation: e.target.value })} /></div></div>) },
    { id: 'stock', title: 'Stock & supplier', description: 'Copies, low level, distributor', error: !(Number.isInteger(stock) && stock >= 0) || !(Number.isInteger(low) && low >= 0), complete: Number.isInteger(stock) && stock >= 0, content: (<div className="space-y-4">{errBar}
      <label className="flex items-center justify-between gap-3">Count copies of this book<Switch checked={form.stockTracked} onCheckedChange={(stockTracked) => patch({ stockTracked })} /></label>
      <div className="grid grid-cols-2 gap-3"><div><Label htmlFor="sm-stock">Copies on hand</Label><Input id="sm-stock" inputMode="numeric" value={form.stock} onChange={(e) => patch({ stock: e.target.value.replace(/\D/g, '') })} className={!(Number.isInteger(stock) && stock >= 0 && stock <= 100000) ? bad : ''} /></div>
        <div><Label htmlFor="sm-low">Warn at or below</Label><Input id="sm-low" inputMode="numeric" value={form.low} onChange={(e) => patch({ low: e.target.value.replace(/\D/g, '') })} className={!(Number.isInteger(low) && low >= 0 && low <= 1000) ? bad : ''} /></div></div>
      <div><Label htmlFor="sm-sup">Restock from (becomes the preferred distributor)</Label>{sel('sm-sup', form.supplierId, (supplierId) => patch({ supplierId }), supplierOpts)}</div></div>) },
    { id: 'talker', title: 'Shelf-talker', description: 'Note, cover, flags', content: (<div className="space-y-4">{errBar}
      <div><Label htmlFor="sm-note">Shelf-talker note (shown on the card; leave empty if you have not written one)</Label><Textarea id="sm-note" value={form.staffNote} maxLength={280} onChange={(e) => patch({ staffNote: e.target.value })} /></div>
      <div><Label htmlFor="sm-cover">Cover image URL (optional)</Label><Input id="sm-cover" value={form.coverImageUrl} onChange={(e) => patch({ coverImageUrl: e.target.value })} /></div>
      <label className="flex items-center justify-between">Featured (Anand’s picks)<Switch checked={form.featured} onCheckedChange={(featured) => patch({ featured })} /></label>
      <label className="flex items-center justify-between">Active<Switch checked={form.active} onCheckedChange={(active) => patch({ active })} /></label>
      <label className="flex items-center justify-between">Demo data (replace price before launch)<Switch checked={form.demo} onCheckedChange={(demo) => patch({ demo })} /></label></div>) },
  ] : [];

  const cols: ColDef<Row>[] = [
    { field: 'title', headerName: 'Title', flex: 2, minWidth: 200 },
    { field: 'author', headerName: 'Author', flex: 1.2, minWidth: 140 },
    { field: 'isbn13', headerName: 'ISBN', width: 150 },
    { field: 'stockOnHand', headerName: 'On hand', width: 105, valueFormatter: (p) => (p.data?.stockTracked ? String(p.value ?? 0) : '—') },
    { field: 'availability', headerName: 'Stock', width: 190,
      valueFormatter: (p) => (p.data?.pendingAudit ? 'Seeded / Pending audit' : AVAIL_LABEL[(p.value as keyof typeof AVAIL_LABEL) ?? 'UNTRACKED'] ?? ''),
      cellClassRules: {
        'text-destructive font-semibold': (p) => p.value === 'OUT' && !p.data?.pendingAudit,
        'text-amber-700 dark:text-amber-400 font-semibold': (p) => p.value === 'LOW' || !!p.data?.pendingAudit,
      } },
    { field: 'priceRupees', headerName: 'Price ₹', width: 105 },
    { field: 'mrpRupees', headerName: 'MRP ₹', width: 100 },
    { field: 'genreLabel', headerName: 'Genre', width: 160 },
    { field: 'sourceText', headerName: 'Publishers / sources', minWidth: 260, flex: 1.5,
      cellRenderer: (p: { data?: Row }) => (p.data ? <SourceBadges sources={p.data.sources} /> : null) },
    { field: 'supplierName', headerName: 'Restock from', width: 200, valueFormatter: (p) => p.value || 'Not set' },
    { field: 'shelfStatus', headerName: 'Shelf', width: 140, valueFormatter: (p) => STATUS_LABEL[p.value as ShelfStatus] ?? '' },
    { field: 'shelfLocation', headerName: 'Location', width: 150 },
    { field: 'active', headerName: 'Active', width: 90 },
  ];
  const actions: RowAction<Row>[] = [
    { label: 'Edit book and stock', icon: Pencil, onClick: (b) => setForm(toForm(b)) },
    { label: 'Publishers & distributors', icon: BookCopy, onClick: (b) => setSourcesOf(b) },
    { label: 'Set restock supplier', icon: Truck, onClick: (b) => setAssign({ book: b, supplierId: b.supplierId == null ? '' : String(b.supplierId) }) },
    ...STATUSES.map((s) => ({ label: `Mark: ${STATUS_LABEL[s]}`, onClick: (b: Row) => shelf.mutate({ id: b.id, s }), hidden: (b: Row) => b.shelfStatus === s })),
    { label: 'Delete', icon: Trash2, danger: true, onClick: (b) => setDel(b) },
  ];
  const chip = (f: Filter, label: string) => (
    <Button key={f} type="button" size="sm" variant={filter === f ? 'default' : 'outline'} aria-pressed={filter === f} onClick={() => setFilter(f)}>{label} ({count(f)})</Button>
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap gap-2" role="group" aria-label="Filter books">
          {chip('ALL', 'All')}{chip('PENDING', 'Pending audit')}{chip('LOW', 'Low')}{chip('OUT', 'Out of stock')}{chip('NO_SUPPLIER', 'No supplier')}{chip('MULTI', '2+ sources')}
        </div>
        <div className="flex flex-wrap gap-2">
          <BulkUploadDialog title="Bulk upload publishers & distributors" columns={['isbn', 'supplier', 'distributor', 'publisher', 'lastInvoiceDate', 'rate', 'discount', 'preferred']} sampleRow={['9781847941831', 'Camp Book Distributors (demo)', '', 'Penguin Random House India', '2026-12-01', '495.38', '38', 'true']} templateName="book-sources-template.csv" onUpload={(file) => productsDeskService.bulkBookSources(file).then((r) => { refresh(); return r; })} />
          <BulkUploadDialog title="Bulk upload books" columns={['title', 'author', 'isbn13', 'genre', 'format', 'price', 'mrp', 'shelfStatus', 'shelfLocation', 'staffNote', 'featured', 'stock']} sampleRow={['Atomic Habits', 'James Clear', '9781847941831', 'SELF_HELP', 'PAPERBACK', '799', '799', 'ON_SHELF', 'Window display', '', 'false', '4']} templateName="books-template.csv" onUpload={(file) => siteService.bulkBooks(file).then((r) => { refresh(); return r; })} />
          <Button onClick={() => setForm({ ...blank })}>Add book</Button>
        </div>
      </div>
      <AdminDataGrid<Row> rowData={shown} columnDefs={cols} actions={actions} emptyMessage="No books match." height="calc(100vh - 340px)" />
      <StepperSheet open={form != null} onOpenChange={(o) => !o && setForm(null)} title={form?.id == null ? 'New book' : `Edit: ${form?.title}`} steps={steps} canSave={!!form && errs.length === 0} saving={save.isPending} onSave={() => form && runSave(form)} />
      <BookSourcesSheet book={sourcesOf} suppliers={suppliers ?? []} onClose={() => setSourcesOf(null)} onChanged={refresh} />
      <Sheet open={assign != null} onOpenChange={(o) => !o && setAssign(null)}>
        <SheetContent className="w-full sm:max-w-md">
          <SheetHeader><SheetTitle>Restock supplier for {assign?.book.title}</SheetTitle><SheetDescription>The restock hub orders this book from the supplier you pick; it also becomes the book’s preferred distributor.</SheetDescription></SheetHeader>
          <div className="space-y-2 py-4"><Label htmlFor="sm-assign">Restock from</Label>{assign && sel('sm-assign', assign.supplierId, (supplierId) => setAssign({ ...assign, supplierId }), supplierOpts)}</div>
          <SheetFooter><Button variant="outline" onClick={() => setAssign(null)}>Close</Button>
            <Button disabled={link.isPending} onClick={() => assign && link.mutate({ id: assign.book.id, sid: assign.supplierId ? Number(assign.supplierId) : null })}>{link.isPending ? 'Saving…' : 'Save'}</Button></SheetFooter>
        </SheetContent>
      </Sheet>
      <ConfirmDialog open={del != null} onOpenChange={() => setDel(null)} title="Delete book?" description={<>This permanently deletes “{del?.title}” and removes it from favourites.</>} confirmLabel="Delete" pendingLabel="Deleting…" pending={remove.isPending} destructive onConfirm={() => del && remove.mutate(del.id)} />
    </div>
  );
}

