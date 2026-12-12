import { useState } from 'react';
import { Pencil, Plus, Star, Trash2 } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { withToast } from '@/lib/apiToast';
import { productsDeskService } from '@/services/productsDeskService';
import type { BookSource, BookSourceInput, Supplier } from '@/types/productsDesk';

export const sourceLabel = (s: Pick<BookSource, 'publisherName' | 'supplierName' | 'distributorName'>) => {
  const dist = s.supplierName || s.distributorName || 'Unknown distributor';
  return s.publisherName ? `${s.publisherName} · ${dist}` : dist;
};
const rupee = (n?: number | null) => (n == null ? null : `₹${Number(n).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`);
const day = (iso?: string | null) => (iso ? new Date(`${iso}T00:00:00`).toLocaleDateString('en-IN', { dateStyle: 'medium' }) : null);
const today = () => new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });
const DECIMAL = /^\d*(\.\d{0,2})?$/;

interface F { id: number | null; supplierId: string; distributor: string; publisher: string; date: string; rate: string; disc: string; preferred: boolean }
const blank: F = { id: null, supplierId: '', distributor: '', publisher: '', date: '', rate: '', disc: '', preferred: false };
const toForm = (s: BookSource): F => ({
  id: s.id, supplierId: s.supplierId == null ? '' : String(s.supplierId), distributor: s.supplierId == null ? s.distributorName ?? '' : '',
  publisher: s.publisherName ?? '', date: s.lastInvoiceDate ?? '', rate: s.lastUnitRate == null ? '' : String(s.lastUnitRate),
  disc: s.lastDiscountPercent == null ? '' : String(s.lastDiscountPercent), preferred: s.preferred,
});

/** Small inline badges for a book's sources (preferred first, marked with a star). */
export function SourceBadges({ sources, max = 3 }: { sources: BookSource[]; max?: number }) {
  if (sources.length === 0) return <span className="text-muted-foreground">None yet</span>;
  const shown = sources.slice(0, max);
  return (
    <span className="flex flex-wrap items-center gap-1">
      {shown.map((s) => (
        <Badge key={s.id} variant={s.preferred ? 'default' : 'secondary'} className="max-w-[220px] truncate font-normal" title={sourceLabel(s)}>
          {s.preferred && <Star size={12} className="mr-1 shrink-0" aria-label="Preferred" />}{s.publisherName || s.supplierName || s.distributorName}
        </Badge>
      ))}
      {sources.length > max && <span className="text-xs text-muted-foreground">+{sources.length - max}</span>}
    </span>
  );
}

/**
 * Every publisher / distributor this ISBN has been bought from, with the last bill date, rate and discount.
 * Anand marks one as preferred: the 9 PM restock run sends the book's purchase order to that supplier.
 */
export function BookSourcesSheet({ book, suppliers, onClose, onChanged }: {
  book: { id: number; title: string; isbn13?: string | null } | null;
  suppliers: Supplier[];
  onClose: () => void;
  onChanged: () => void;
}) {
  const qc = useQueryClient();
  const open = book != null;
  const { data: sources } = useQuery({
    queryKey: ['book-sources', book?.id], queryFn: () => productsDeskService.bookSources(book?.id), enabled: open,
  });
  const [form, setForm] = useState<F | null>(null);
  const [del, setDel] = useState<BookSource | null>(null);
  const patch = (p: Partial<F>) => setForm((f) => (f ? { ...f, ...p } : f));
  const changed = () => {
    qc.invalidateQueries({ queryKey: ['book-sources'] });
    onChanged();
  };

  const prefer = useMutation({ mutationFn: (id: number) => withToast(productsDeskService.preferBookSource(id), 'Preferred distributor saved'), onSuccess: changed });
  const remove = useMutation({ mutationFn: (id: number) => withToast(productsDeskService.deleteBookSource(id), 'Source removed'), onSuccess: () => { setDel(null); changed(); } });
  const save = useMutation({
    mutationFn: (f: F) => {
      const body: BookSourceInput = {
        bookId: book?.id ?? null, supplierId: f.supplierId ? Number(f.supplierId) : null,
        distributorName: f.supplierId ? null : f.distributor.trim() || null, publisherName: f.publisher.trim() || null,
        lastInvoiceDate: f.date || null, lastUnitRate: f.rate.trim() ? Number(f.rate) : null,
        lastDiscountPercent: f.disc.trim() ? Number(f.disc) : null, preferred: f.preferred,
      };
      return withToast(f.id == null ? productsDeskService.createBookSource(body) : productsDeskService.updateBookSource(f.id, body), 'Source saved');
    },
    onSuccess: () => { setForm(null); changed(); },
  });

  const errs: string[] = [];
  if (form) {
    if (!form.supplierId && !form.distributor.trim()) errs.push('Choose a supplier or type the distributor’s name.');
    if (form.distributor.trim().length > 120) errs.push('Distributor name: up to 120 characters.');
    if (form.publisher.trim().length > 120) errs.push('Publisher name: up to 120 characters.');
    if (form.date && form.date > today()) errs.push('Last bill date cannot be in the future.');
    if (form.rate.trim() && !(DECIMAL.test(form.rate.trim()) && Number(form.rate) >= 0 && Number(form.rate) <= 200000)) errs.push('Rate per copy must be ₹0 to ₹2,00,000 (up to 2 decimals).');
    if (form.disc.trim() && !(DECIMAL.test(form.disc.trim()) && Number(form.disc) >= 0 && Number(form.disc) <= 100)) errs.push('Discount must be 0 to 100%.');
  }
  const bad = 'border-destructive focus-visible:ring-destructive';
  const list = sources ?? [];

  return (
    <Sheet open={open} onOpenChange={(o) => { if (!o) { setForm(null); onClose(); } }}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-lg">
        <SheetHeader>
          <SheetTitle>Publishers &amp; distributors</SheetTitle>
          <SheetDescription>{book?.title}{book?.isbn13 ? ` · ISBN ${book.isbn13}` : ''}. Every bill you add to stock records who it came from. The starred one is where the 9 PM restock sends this book.</SheetDescription>
        </SheetHeader>
        <div className="space-y-4 py-4">
          {list.length === 0 ? <p className="rounded border border-dashed p-4 text-center text-muted-foreground">No sources yet. Add one, or add a bill for this book to stock.</p> : (
            <ul className="space-y-2">
              {list.map((s) => (
                <li key={s.id} className={`rounded border p-3 ${s.preferred ? 'border-primary bg-primary/5' : 'bg-card'}`}>
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div className="min-w-0">
                      <p className="font-medium">{s.publisherName || 'Publisher not recorded'}</p>
                      <p className="text-sm">{s.supplierName || s.distributorName || 'Unknown distributor'}{s.supplierId == null && <span className="text-muted-foreground"> (not set up as a supplier)</span>}</p>
                      <p className="text-xs text-muted-foreground">
                        {[day(s.lastInvoiceDate) && `Last bill ${day(s.lastInvoiceDate)}${s.lastInvoiceNo ? ` (#${s.lastInvoiceNo})` : ''}`,
                          rupee(s.lastUnitRate) && `${rupee(s.lastUnitRate)} per copy`,
                          s.lastDiscountPercent != null && `${s.lastDiscountPercent}% off`,
                          s.billCount > 0 && `${s.copiesBought} copies over ${s.billCount} bill${s.billCount === 1 ? '' : 's'}`,
                          s.demo && 'demo data'].filter(Boolean).join(' · ') || 'No bill details yet'}
                      </p>
                    </div>
                    {s.preferred ? <Badge><Star size={12} className="mr-1" aria-hidden="true" />Preferred</Badge> : null}
                  </div>
                  <div className="mt-2 flex flex-wrap gap-2">
                    {!s.preferred && <Button size="sm" disabled={prefer.isPending} onClick={() => prefer.mutate(s.id)}><Star size={16} className="mr-1" />Make preferred</Button>}
                    <Button size="sm" variant="outline" onClick={() => setForm(toForm(s))} aria-label={`Edit ${sourceLabel(s)}`}><Pencil size={16} className="mr-1" />Edit</Button>
                    <Button size="sm" variant="ghost" onClick={() => setDel(s)} aria-label={`Remove ${sourceLabel(s)}`}><Trash2 size={16} className="mr-1" />Remove</Button>
                  </div>
                  {s.preferred && s.supplierId == null && <p className="mt-2 text-xs text-muted-foreground">This distributor is not a supplier yet, so restock cannot route to it. Add it under Suppliers, then edit this source.</p>}
                </li>
              ))}
            </ul>
          )}

          {form ? (
            <form className="space-y-3 rounded border bg-secondary p-3" onSubmit={(e) => { e.preventDefault(); if (errs.length === 0) save.mutate(form); }} aria-label={form.id == null ? 'Add source' : 'Edit source'}>
              <h3 className="font-semibold">{form.id == null ? 'Add a source' : 'Edit source'}</h3>
              {errs.length > 0 && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errs.map((m) => <li key={m}>{m}</li>)}</ul></div>}
              <div><Label htmlFor="bs-sup">Supplier</Label>
                <select id="bs-sup" className={`h-10 w-full rounded-md border bg-background px-2 ${!form.supplierId && !form.distributor.trim() ? bad : ''}`} value={form.supplierId} onChange={(e) => patch({ supplierId: e.target.value })}>
                  <option value="">Not a saved supplier (type the name below)</option>
                  {suppliers.map((s) => <option key={s.id} value={s.id}>{s.supplierName}{s.marketArea ? ` (${s.marketArea})` : ''}</option>)}
                </select></div>
              {!form.supplierId && <div><Label htmlFor="bs-dist">Distributor name</Label><Input id="bs-dist" maxLength={120} value={form.distributor} onChange={(e) => patch({ distributor: e.target.value })} className={!form.distributor.trim() ? bad : ''} /></div>}
              <div><Label htmlFor="bs-pub">Publisher</Label><Input id="bs-pub" maxLength={120} placeholder="e.g. Penguin Random House India" value={form.publisher} onChange={(e) => patch({ publisher: e.target.value })} /></div>
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
                <div><Label htmlFor="bs-date">Last bill date</Label><Input id="bs-date" type="date" max={today()} value={form.date} onChange={(e) => patch({ date: e.target.value })} className={form.date > today() ? bad : ''} /></div>
                <div><Label htmlFor="bs-rate">Rate ₹ / copy</Label><Input id="bs-rate" inputMode="decimal" value={form.rate} onChange={(e) => patch({ rate: e.target.value.replace(/[^\d.]/g, '') })} className={form.rate.trim() && !(DECIMAL.test(form.rate) && Number(form.rate) <= 200000) ? bad : ''} /></div>
                <div><Label htmlFor="bs-disc">Discount %</Label><Input id="bs-disc" inputMode="decimal" value={form.disc} onChange={(e) => patch({ disc: e.target.value.replace(/[^\d.]/g, '') })} className={form.disc.trim() && !(DECIMAL.test(form.disc) && Number(form.disc) <= 100) ? bad : ''} /></div>
              </div>
              <label className="flex items-center justify-between gap-3">Preferred distributor for restock<Switch checked={form.preferred} onCheckedChange={(preferred) => patch({ preferred })} /></label>
              <div className="flex flex-wrap justify-end gap-2">
                <Button type="button" variant="outline" onClick={() => setForm(null)}>Cancel</Button>
                <Button type="submit" disabled={errs.length > 0 || save.isPending}>{save.isPending ? 'Saving…' : 'Save source'}</Button>
              </div>
            </form>
          ) : (
            <Button variant="outline" onClick={() => setForm({ ...blank, preferred: list.length === 0 })}><Plus size={18} className="mr-2" />Add publisher / distributor</Button>
          )}
        </div>
        <ConfirmDialog open={del != null} onOpenChange={() => setDel(null)} title="Remove this source?" description={del ? <>“{sourceLabel(del)}” is removed from this book’s list.{del.preferred ? ' Another source becomes preferred.' : ''}</> : null}
          confirmLabel="Remove" pendingLabel="Removing…" pending={remove.isPending} destructive onConfirm={() => del && remove.mutate(del.id)} />
      </SheetContent>
    </Sheet>
  );
}
