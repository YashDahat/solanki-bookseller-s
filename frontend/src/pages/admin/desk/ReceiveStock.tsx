import { useState } from 'react';
import { Camera } from 'lucide-react';
import { toast } from 'sonner';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import BarcodeScanner from '@/components/site/BarcodeScanner';
import BarcodeImageButton from '@/components/site/BarcodeImageButton';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { withToast } from '@/lib/apiToast';
import { siteService, type UpsertBook } from '@/services/siteService';
import { stockService } from '@/services/stockService';
import type { SiteBook } from '@/types/site';
import '@/types/siteStock';

const GENRES = ['GRAPHIC_NOVELS_MANGA', 'BOX_SETS', 'LITERARY_FICTION', 'BESTSELLERS', 'SELF_HELP', 'CHILDRENS', 'NON_FICTION', 'MARATHI'];
const FORMATS = ['PAPERBACK', 'HARDCOVER', 'BOX_SET'];
type NewBook = UpsertBook & { stockTracked: boolean; stockOnHand: number; lowStockThreshold: number };
const BLANK = { title: '', author: '', genre: 'BESTSELLERS', format: 'PAPERBACK', price: '', shelfLocation: '' };

export default function ReceiveStock() {
  const qc = useQueryClient();
  const [scan, setScan] = useState(false);
  const [isbn, setIsbn] = useState('');
  const [copies, setCopies] = useState('1');
  const [recent, setRecent] = useState<{ title: string; added: number; now: number }[]>([]);
  const [unknown, setUnknown] = useState<string | null>(null);
  const [f, setF] = useState(BLANK);
  const n = Number(copies);
  const copiesOk = Number.isInteger(n) && n >= 1 && n <= 500;

  const refresh = () => { qc.invalidateQueries({ queryKey: ['admin-books'] }); qc.invalidateQueries({ queryKey: ['desk-summary'] }); };
  const log = (b: SiteBook, added: number) => setRecent((r) => [{ title: b.title, added, now: b.stockOnHand ?? added }, ...r].slice(0, 6));

  const receive = useMutation({
    mutationFn: (code: string) => stockService.receive(code, n),
    onSuccess: (r, code) => {
      refresh();
      if (r.found) { log(r.book, n); setUnknown(null); setIsbn(''); toast.success(`${r.book.title}: +${n}, now ${r.book.stockOnHand ?? n}`); }
      else { setUnknown(r.isbn || code); }
    },
  });
  const go = (code: string) => { if (!copiesOk) { toast.warning('Copies must be between 1 and 500'); return; } receive.mutate(code.replace(/[-\s]/g, '')); };
  // A scan or uploaded photo drops the ISBN into the field; staff set the copies, then press Add copies.
  const fill = (code: string) => setIsbn(code.replace(/[-\s]/g, ''));

  const price = Number(f.price);
  const errs: string[] = [];
  if (!f.title.trim()) errs.push('Title is required.');
  if (!f.author.trim()) errs.push('Author is required.');
  if (!(price >= 1 && price <= 200000)) errs.push('Price must be between 1 and 2,00,000 rupees.');
  const create = useMutation({
    mutationFn: () => {
      const body: NewBook = { title: f.title.trim(), author: f.author.trim(), isbn13: unknown, genre: f.genre, format: f.format, priceRupees: price, shelfStatus: 'ON_SHELF', shelfLocation: f.shelfLocation.trim() || null, active: true, stockTracked: true, stockOnHand: n, lowStockThreshold: 2 };
      return withToast(siteService.createBook(body), 'Book added with stock');
    },
    onSuccess: (b) => { refresh(); log(b, n); setUnknown(null); setIsbn(''); setF(BLANK); },
  });

  return (
    <div className="grid max-w-3xl gap-6">
      <section className="space-y-3" aria-label="Receive copies">
        <p className="text-muted-foreground">Scan a delivery barcode. Known books get the copies added straight away; a new ISBN opens a short form.</p>
        <div className="flex flex-wrap items-end gap-3">
          <div className="min-w-[12rem] flex-1"><Label htmlFor="rs-isbn">ISBN</Label><Input id="rs-isbn" className="h-12" inputMode="numeric" value={isbn} onChange={(e) => setIsbn(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter' && isbn.trim()) go(isbn); }} /></div>
          <div className="w-28"><Label htmlFor="rs-n">Copies</Label><Input id="rs-n" className={`h-12 ${copiesOk ? '' : 'border-destructive'}`} inputMode="numeric" value={copies} onChange={(e) => setCopies(e.target.value.replace(/\D/g, ''))} /></div>
          <Button className="h-12" disabled={!isbn.trim() || !copiesOk || receive.isPending} onClick={() => go(isbn)}>Add copies</Button>
          <BarcodeImageButton onDetect={fill} className="h-12" />
          <Button className="h-12" variant={scan ? 'default' : 'outline'} onClick={() => setScan((s) => !s)} aria-pressed={scan}><Camera size={18} className="mr-2" />{scan ? 'Stop' : 'Scan'}</Button>
        </div>
        {scan && <BarcodeScanner onDetect={fill} />}
      </section>

      {unknown && (
        <section className="space-y-3 rounded border bg-card p-4" aria-label="New book">
          <h2 className="text-lg font-semibold">New book: ISBN {unknown}</h2>
          {errs.length > 0 && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errs.map((e) => <li key={e}>{e}</li>)}</ul></div>}
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="sm:col-span-2"><Label htmlFor="nb-t">Title</Label><Input id="nb-t" value={f.title} className={!f.title.trim() ? 'border-destructive' : ''} onChange={(e) => setF({ ...f, title: e.target.value })} /></div>
            <div><Label htmlFor="nb-a">Author</Label><Input id="nb-a" value={f.author} className={!f.author.trim() ? 'border-destructive' : ''} onChange={(e) => setF({ ...f, author: e.target.value })} /></div>
            <div><Label htmlFor="nb-p">Price in rupees (from the shop sticker)</Label><Input id="nb-p" inputMode="numeric" value={f.price} className={!(price >= 1) ? 'border-destructive' : ''} onChange={(e) => setF({ ...f, price: e.target.value.replace(/\D/g, '') })} /></div>
            <div><Label htmlFor="nb-g">Genre</Label><select id="nb-g" className="h-10 w-full rounded-md border bg-background px-2" value={f.genre} onChange={(e) => setF({ ...f, genre: e.target.value })}>{GENRES.map((g) => <option key={g} value={g}>{g.replace(/_/g, ' ').toLowerCase()}</option>)}</select></div>
            <div><Label htmlFor="nb-f">Format</Label><select id="nb-f" className="h-10 w-full rounded-md border bg-background px-2" value={f.format} onChange={(e) => setF({ ...f, format: e.target.value })}>{FORMATS.map((g) => <option key={g} value={g}>{g.toLowerCase()}</option>)}</select></div>
            <div className="sm:col-span-2"><Label htmlFor="nb-s">Shelf location (optional)</Label><Input id="nb-s" value={f.shelfLocation} maxLength={80} onChange={(e) => setF({ ...f, shelfLocation: e.target.value })} /></div>
          </div>
          <div className="flex gap-3"><Button disabled={errs.length > 0 || !copiesOk || create.isPending} onClick={() => create.mutate()}>{create.isPending ? 'Saving...' : `Save with ${copiesOk ? n : '?'} copies`}</Button><Button variant="outline" onClick={() => setUnknown(null)}>Cancel</Button></div>
        </section>
      )}

      {recent.length > 0 && (
        <section aria-label="Received so far"><h2 className="mb-2 text-lg font-semibold">Received so far</h2>
          <ul className="divide-y rounded border bg-card">{recent.map((r, i) => <li key={i} className="flex justify-between p-3"><span>{r.title}</span><span>+{r.added} (now {r.now})</span></li>)}</ul></section>
      )}
    </div>
  );
}
