import { useState } from 'react';
import { Pencil, Trash2 } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ColDef } from 'ag-grid-community';
import { AdminDataGrid } from '@/components/admin/AdminDataGrid';
import { type RowAction } from '@/components/admin/RowActionsCell';
import { BulkUploadDialog } from '@/components/admin/BulkUploadDialog';
import { StepperSheet, type WizardStep } from '@/components/admin/StepperSheet';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { Textarea } from '@/components/ui/textarea';
import { Button } from '@/components/ui/button';
import { withToast } from '@/lib/apiToast';
import { siteService, type UpsertBook } from '@/services/siteService';
import type { ShelfStatus, SiteBook } from '@/types/site';

const GENRES = ['GRAPHIC_NOVELS_MANGA', 'BOX_SETS', 'LITERARY_FICTION', 'BESTSELLERS', 'SELF_HELP', 'CHILDRENS', 'NON_FICTION', 'MARATHI'];
const FORMATS = ['PAPERBACK', 'HARDCOVER', 'BOX_SET'];
const STATUSES: ShelfStatus[] = ['ON_SHELF', 'CAN_SOURCE', 'OUT_OF_PRINT'];
const STATUS_LABEL: Record<ShelfStatus, string> = { ON_SHELF: 'On the shelf', CAN_SOURCE: 'Can be sourced', OUT_OF_PRINT: 'Out of print' };

interface F { id: number | null; title: string; author: string; isbn13: string; genre: string; format: string; price: string; mrp: string; shelfStatus: ShelfStatus; shelfLocation: string; staffNote: string; coverImageUrl: string; featured: boolean; active: boolean; demo: boolean }
const blank: F = { id: null, title: '', author: '', isbn13: '', genre: 'BESTSELLERS', format: 'PAPERBACK', price: '', mrp: '', shelfStatus: 'ON_SHELF', shelfLocation: '', staffNote: '', coverImageUrl: '', featured: false, active: true, demo: false };
const toForm = (b: SiteBook): F => ({ id: b.id, title: b.title, author: b.author, isbn13: b.isbn13 ?? '', genre: b.genre, format: b.format, price: String(b.priceRupees), mrp: String(b.mrpRupees), shelfStatus: b.shelfStatus, shelfLocation: b.shelfLocation ?? '', staffNote: b.staffNote ?? '', coverImageUrl: b.coverImageUrl ?? '', featured: b.featured, active: b.active, demo: b.demo });

export default function AdminBooksPage() {
  const qc = useQueryClient();
  const { data: books } = useQuery({ queryKey: ['admin-books'], queryFn: siteService.adminBooks });
  const refresh = () => qc.invalidateQueries({ queryKey: ['admin-books'] });
  const [form, setForm] = useState<F | null>(null);
  const [del, setDel] = useState<SiteBook | null>(null);
  const patch = (p: Partial<F>) => setForm((f) => (f ? { ...f, ...p } : f));

  const save = useMutation({
    mutationFn: (f: F) => {
      const body: UpsertBook = { title: f.title.trim(), author: f.author.trim(), isbn13: f.isbn13.trim() || null, genre: f.genre, format: f.format, priceRupees: Number(f.price), mrpRupees: f.mrp.trim() ? Number(f.mrp) : null, shelfStatus: f.shelfStatus, shelfLocation: f.shelfLocation.trim() || null, staffNote: f.staffNote.trim() || null, coverImageUrl: f.coverImageUrl.trim() || null, featured: f.featured, active: f.active, demo: f.demo };
      return withToast(f.id == null ? siteService.createBook(body) : siteService.updateBook(f.id, body), 'Book saved');
    },
    onSuccess: () => { setForm(null); refresh(); },
  });
  const remove = useMutation({ mutationFn: (id: number) => withToast(siteService.deleteBook(id), 'Book deleted'), onSuccess: () => { setDel(null); refresh(); } });
  const shelf = useMutation({ mutationFn: ({ id, s }: { id: number; s: ShelfStatus }) => withToast(siteService.setShelfStatus(id, s), 'Shelf status updated'), onSuccess: refresh });

  const price = Number(form?.price);
  const mrp = form?.mrp.trim() ? Number(form.mrp) : null;
  const errs: string[] = [];
  if (form) {
    if (!form.title.trim()) errs.push('Title is required.');
    if (!form.author.trim()) errs.push('Author is required.');
    if (!(price >= 1 && price <= 200000)) errs.push('Price must be between ₹1 and ₹2,00,000.');
    if (mrp != null && mrp < price) errs.push('MRP cannot be below the price.');
    if (form.isbn13.trim() && !/^\d{13}$/.test(form.isbn13.trim())) errs.push('ISBN must be 13 digits.');
    if (form.staffNote.length > 280) errs.push('Shelf-talker note: up to 280 characters.');
  }
  const errBar = errs.length > 0 && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errs.map((e) => <li key={e}>{e}</li>)}</ul></div>;
  const sel = (v: string, on: (s: string) => void, opts: string[]) => <select className="h-10 w-full rounded-md border bg-background px-2" value={v} onChange={(e) => on(e.target.value)}>{opts.map((o) => <option key={o} value={o}>{o.replace(/_/g, ' ').toLowerCase()}</option>)}</select>;

  const steps: WizardStep[] = form ? [
    { id: 'details', title: 'Details', description: 'Title, author, genre', error: !form.title.trim() || !form.author.trim(), complete: !!form.title.trim() && !!form.author.trim(), content: (<div className="space-y-4">{errBar}
      <div><Label>Title</Label><Input value={form.title} onChange={(e) => patch({ title: e.target.value })} className={!form.title.trim() ? 'border-destructive' : ''} /></div>
      <div><Label>Author</Label><Input value={form.author} onChange={(e) => patch({ author: e.target.value })} className={!form.author.trim() ? 'border-destructive' : ''} /></div>
      <div><Label>ISBN-13 (optional)</Label><Input value={form.isbn13} onChange={(e) => patch({ isbn13: e.target.value })} /></div>
      <div className="grid grid-cols-2 gap-3"><div><Label>Genre</Label>{sel(form.genre, (genre) => patch({ genre }), GENRES)}</div><div><Label>Format</Label>{sel(form.format, (format) => patch({ format }), FORMATS)}</div></div></div>) },
    { id: 'price', title: 'Price & shelf', description: 'Price, status, location', error: !(price >= 1), complete: price >= 1, content: (<div className="space-y-4">{errBar}
      <div className="grid grid-cols-2 gap-3"><div><Label>Price (₹)</Label><Input inputMode="numeric" value={form.price} onChange={(e) => patch({ price: e.target.value })} className={!(price >= 1) ? 'border-destructive' : ''} /></div><div><Label>MRP (₹, optional)</Label><Input inputMode="numeric" value={form.mrp} onChange={(e) => patch({ mrp: e.target.value })} /></div></div>
      <div><Label>Shelf status</Label>{sel(form.shelfStatus, (s) => patch({ shelfStatus: s as ShelfStatus }), STATUSES)}</div>
      <div><Label>Shelf location (e.g. Front corridor rack, Manga stack)</Label><Input value={form.shelfLocation} maxLength={80} onChange={(e) => patch({ shelfLocation: e.target.value })} /></div></div>) },
    { id: 'talker', title: 'Shelf-talker', description: 'Note, cover, flags', content: (<div className="space-y-4">{errBar}
      <div><Label>Shelf-talker note (shown on the card; leave empty if you have not written one)</Label><Textarea value={form.staffNote} maxLength={280} onChange={(e) => patch({ staffNote: e.target.value })} /></div>
      <div><Label>Cover image URL (optional)</Label><Input value={form.coverImageUrl} onChange={(e) => patch({ coverImageUrl: e.target.value })} /></div>
      <label className="flex items-center justify-between">Featured (Anand’s picks)<Switch checked={form.featured} onCheckedChange={(featured) => patch({ featured })} /></label>
      <label className="flex items-center justify-between">Active<Switch checked={form.active} onCheckedChange={(active) => patch({ active })} /></label>
      <label className="flex items-center justify-between">Demo data (replace price before launch)<Switch checked={form.demo} onCheckedChange={(demo) => patch({ demo })} /></label></div>) },
  ] : [];

  const cols: ColDef<SiteBook>[] = [
    { field: 'title', headerName: 'Title', flex: 2, minWidth: 200 },
    { field: 'author', headerName: 'Author', flex: 1.2, minWidth: 140 },
    { field: 'genreLabel', headerName: 'Genre', width: 170 },
    { field: 'priceRupees', headerName: 'Price ₹', width: 110 },
    { field: 'shelfStatus', headerName: 'Shelf status', width: 150, valueFormatter: (p) => STATUS_LABEL[p.value as ShelfStatus] ?? '' },
    { field: 'shelfLocation', headerName: 'Location', width: 160 },
    { field: 'featured', headerName: 'Featured', width: 110 },
    { field: 'demo', headerName: 'Demo', width: 90, valueFormatter: (p) => (p.value ? 'Demo' : '') },
    { field: 'active', headerName: 'Active', width: 90 },
  ];
  const actions: RowAction<SiteBook>[] = [
    { label: 'Edit', icon: Pencil, onClick: (b) => setForm(toForm(b)) },
    ...STATUSES.map((s) => ({ label: `Mark: ${STATUS_LABEL[s]}`, onClick: (b: SiteBook) => shelf.mutate({ id: b.id, s }), hidden: (b: SiteBook) => b.shelfStatus === s })),
    { label: 'Delete', icon: Trash2, danger: true, onClick: (b) => setDel(b) },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Books</h1>
        <div className="flex gap-2">
          <BulkUploadDialog title="Bulk upload books" columns={['title', 'author', 'isbn13', 'genre', 'format', 'price', 'mrp', 'shelfStatus', 'shelfLocation', 'staffNote', 'featured']} sampleRow={['Atomic Habits', 'James Clear', '', 'SELF_HELP', 'PAPERBACK', '799', '799', 'ON_SHELF', 'Window display', '', 'false']} templateName="books-template.csv" onUpload={(file) => siteService.bulkBooks(file).then((r) => { refresh(); return r; })} />
          <Button onClick={() => setForm({ ...blank })}>Add book</Button>
        </div>
      </div>
      <AdminDataGrid<SiteBook> rowData={books ?? []} columnDefs={cols} actions={actions} emptyMessage="No books yet." />
      <StepperSheet open={form != null} onOpenChange={(o) => !o && setForm(null)} title={form?.id == null ? 'New book' : `Edit: ${form?.title}`} steps={steps} canSave={!!form && errs.length === 0} saving={save.isPending} onSave={() => form && save.mutate(form)} />
      <ConfirmDialog open={del != null} onOpenChange={() => setDel(null)} title="Delete book?" description={<>This permanently deletes “{del?.title}” and removes it from favourites.</>} confirmLabel="Delete" pendingLabel="Deleting…" pending={remove.isPending} destructive onConfirm={() => del && remove.mutate(del.id)} />
    </div>
  );
}
