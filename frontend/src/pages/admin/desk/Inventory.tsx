import { useState } from 'react';
import { Pencil } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ColDef } from 'ag-grid-community';
import { AdminDataGrid } from '@/components/admin/AdminDataGrid';
import { type RowAction } from '@/components/admin/RowActionsCell';
import { Sheet, SheetContent, SheetFooter, SheetHeader, SheetTitle } from '@/components/ui/sheet';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { withToast } from '@/lib/apiToast';
import { siteService, type UpsertBook } from '@/services/siteService';
import type { SiteBook } from '@/types/site';
import '@/types/siteStock';

type Body = UpsertBook & { stockTracked: boolean; stockOnHand: number; lowStockThreshold: number };
const LABEL = { IN_STOCK: 'In stock', LOW: 'Low', OUT: 'Out of stock', UNTRACKED: 'Not counted' } as const;

export default function Inventory() {
  const qc = useQueryClient();
  const { data: books } = useQuery({ queryKey: ['admin-books'], queryFn: siteService.adminBooks });
  const [edit, setEdit] = useState<SiteBook | null>(null);
  const [isbn, setIsbn] = useState('');
  const [tracked, setTracked] = useState(false);
  const [stock, setStock] = useState('0');
  const [low, setLow] = useState('2');

  const open = (b: SiteBook) => { setEdit(b); setIsbn(b.isbn13 ?? ''); setTracked(!!b.stockTracked); setStock(String(b.stockOnHand ?? 0)); setLow(String(b.lowStockThreshold ?? 2)); };
  const s = Number(stock), t = Number(low);
  const errs: string[] = [];
  if (isbn.trim() && !/^[\d\s-]{10,17}$/.test(isbn.trim())) errs.push('ISBN must be 10 or 13 digits.');
  if (!(Number.isInteger(s) && s >= 0 && s <= 100000)) errs.push('Stock must be a whole number from 0 to 100000.');
  if (!(Number.isInteger(t) && t >= 0 && t <= 1000)) errs.push('Low-stock level must be from 0 to 1000.');

  const save = useMutation({
    mutationFn: () => {
      const b = edit as SiteBook;
      const body: Body = { title: b.title, author: b.author, isbn13: isbn.trim() ? isbn.replace(/[-\s]/g, '') : null, genre: b.genre, format: b.format, priceRupees: b.priceRupees, mrpRupees: b.mrpRupees, shelfStatus: b.shelfStatus, shelfLocation: b.shelfLocation ?? null, staffNote: b.staffNote ?? null, coverImageUrl: b.coverImageUrl ?? null, featured: b.featured, active: b.active, demo: b.demo, stockTracked: tracked, stockOnHand: s, lowStockThreshold: t };
      return withToast(siteService.updateBook(b.id, body), 'Stock saved');
    },
    onSuccess: () => { setEdit(null); qc.invalidateQueries({ queryKey: ['admin-books'] }); qc.invalidateQueries({ queryKey: ['desk-summary'] }); },
  });

  const cols: ColDef<SiteBook>[] = [
    { field: 'title', headerName: 'Title', flex: 2, minWidth: 200 },
    { field: 'isbn13', headerName: 'ISBN', width: 150 },
    { field: 'stockOnHand', headerName: 'On hand', width: 110, valueFormatter: (p) => (p.data?.stockTracked ? String(p.value ?? 0) : '') },
    { field: 'availability', headerName: 'Status', width: 130, valueFormatter: (p) => LABEL[(p.value as keyof typeof LABEL) ?? 'UNTRACKED'] ?? '' },
    { field: 'lowStockThreshold', headerName: 'Low at', width: 100 },
    { field: 'priceRupees', headerName: 'Price', width: 100 },
  ];
  const actions: RowAction<SiteBook>[] = [{ label: 'Edit stock and ISBN', icon: Pencil, onClick: open }];

  return (
    <div className="space-y-3">
      <AdminDataGrid<SiteBook> rowData={books ?? []} columnDefs={cols} actions={actions} emptyMessage="No books yet." height="calc(100vh - 320px)" />
      <Sheet open={edit != null} onOpenChange={(o) => !o && setEdit(null)}>
        <SheetContent className="w-full sm:max-w-md">
          <SheetHeader><SheetTitle>{edit?.title}</SheetTitle></SheetHeader>
          <div className="space-y-4 py-4">
            {errs.length > 0 && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errs.map((e) => <li key={e}>{e}</li>)}</ul></div>}
            <div><Label htmlFor="iv-isbn">ISBN (10 or 13 digits)</Label><Input id="iv-isbn" inputMode="numeric" value={isbn} onChange={(e) => setIsbn(e.target.value)} /></div>
            <label className="flex items-center justify-between">Count copies of this book<Switch checked={tracked} onCheckedChange={setTracked} /></label>
            <div><Label htmlFor="iv-s">Copies on hand</Label><Input id="iv-s" inputMode="numeric" value={stock} onChange={(e) => setStock(e.target.value.replace(/\D/g, ''))} /></div>
            <div><Label htmlFor="iv-l">Warn when copies are at or below</Label><Input id="iv-l" inputMode="numeric" value={low} onChange={(e) => setLow(e.target.value.replace(/\D/g, ''))} /></div>
          </div>
          <SheetFooter><Button variant="outline" onClick={() => setEdit(null)}>Close</Button><Button disabled={errs.length > 0 || save.isPending} onClick={() => save.mutate()}>{save.isPending ? 'Saving...' : 'Save'}</Button></SheetFooter>
        </SheetContent>
      </Sheet>
    </div>
  );
}
