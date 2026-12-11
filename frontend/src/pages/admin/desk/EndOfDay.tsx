import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { withToast } from '@/lib/apiToast';
import { inr } from '@/lib/format';
import { stockService } from '@/services/stockService';
import { PAY_LABEL, type CounterSale } from '@/types/siteStock';
import '@/types/siteStock';

const today = () => new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Kolkata' });

export default function EndOfDay() {
  const qc = useQueryClient();
  const [date, setDate] = useState(today());
  const { data: sum } = useQuery({ queryKey: ['desk-summary', date], queryFn: () => stockService.summary(date) });
  const { data: sales } = useQuery({ queryKey: ['desk-sales', date], queryFn: () => stockService.sales(date) });
  const [target, setTarget] = useState<CounterSale | null>(null);
  const [reason, setReason] = useState('');
  const reasonOk = reason.trim().length >= 1 && reason.trim().length <= 200;
  const voidIt = useMutation({
    mutationFn: () => withToast(stockService.voidSale((target as CounterSale).id, reason.trim()), 'Sale voided, copies returned'),
    onSuccess: () => { setTarget(null); setReason(''); qc.invalidateQueries({ queryKey: ['desk-summary'] }); qc.invalidateQueries({ queryKey: ['desk-sales'] }); qc.invalidateQueries({ queryKey: ['admin-books'] }); },
  });
  const card = (label: string, value: string) => <div className="rounded border bg-card p-4"><p className="text-sm text-muted-foreground">{label}</p><p className="text-2xl font-semibold">{value}</p></div>;

  return (
    <div className="space-y-6">
      <div className="max-w-xs"><Label htmlFor="eod-d">Day</Label><Input id="eod-d" type="date" value={date} max={today()} onChange={(e) => e.target.value && setDate(e.target.value)} /></div>
      {sum && (
        <>
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
            {card('Sales', String(sum.salesCount))}{card('Books sold', String(sum.booksSold))}{card('Total', inr(sum.totalRupees))}
            {card('Cash / UPI / Razorpay', `${inr(sum.cashRupees)} / ${inr(sum.upiRupees)} / ${inr(sum.razorpayRupees ?? 0)}`)}
          </div>
          <div className="grid gap-6 lg:grid-cols-2">
            <section><h2 className="mb-2 text-lg font-semibold">Top books</h2>{sum.topBooks.length === 0 ? <p className="text-muted-foreground">No sales yet.</p> : <ul className="divide-y rounded border bg-card">{sum.topBooks.map((b) => <li key={b.title} className="flex justify-between p-3"><span>{b.title}</span><span>{b.quantity}</span></li>)}</ul>}</section>
            <section><h2 className="mb-2 text-lg font-semibold">Low stock</h2>{sum.lowStock.length === 0 ? <p className="text-muted-foreground">Nothing running low.</p> : <ul className="divide-y rounded border bg-card">{sum.lowStock.map((b) => <li key={b.id} className="flex justify-between p-3"><span>{b.title}</span><span className="font-semibold">{b.stockOnHand ?? 0} left</span></li>)}</ul>}</section>
          </div>
        </>
      )}
      <section><h2 className="mb-2 text-lg font-semibold">Sales{sum && sum.voidedCount > 0 ? ` (${sum.voidedCount} voided)` : ''}</h2>
        {(sales ?? []).length === 0 ? <p className="text-muted-foreground">No counter sales on this day.</p> : (
          <ul className="divide-y rounded border bg-card">{(sales ?? []).map((s) => (
            <li key={s.id} className="flex flex-wrap items-center justify-between gap-2 p-3">
              <span><span className="font-medium">{s.saleNumber}</span> <span className="text-sm text-muted-foreground">{new Date(s.createdAt).toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit' })} · {PAY_LABEL[s.paymentMethod] ?? s.paymentMethod} · {s.items.map((i) => `${i.title} ×${i.quantity}`).join(', ')}</span></span>
              <span className="flex items-center gap-3">{s.status === 'VOIDED' ? <span className="text-sm text-destructive">Voided</span> : <span className="font-semibold">{inr(s.totalRupees)}</span>}
                {s.status === 'COMPLETED' && <Button size="sm" variant="outline" onClick={() => { setTarget(s); setReason(''); }}>Void</Button>}</span>
            </li>))}</ul>
        )}
      </section>
      <Dialog open={target != null} onOpenChange={(o) => !o && setTarget(null)}>
        <DialogContent>
          <DialogHeader><DialogTitle>Void {target?.saleNumber}?</DialogTitle><DialogDescription>{target?.paymentMethod === 'RAZORPAY'
            ? `The copies go back into stock. Refund the customer from the Razorpay dashboard (payment ${target?.gatewayPaymentId ?? ''}).`
            : 'The copies go back into stock. Refund the customer yourself if they already paid.'}</DialogDescription></DialogHeader>
          <Label htmlFor="void-r">Reason</Label><Input id="void-r" maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)} />
          <DialogFooter><Button variant="outline" onClick={() => setTarget(null)}>Keep sale</Button><Button variant="destructive" disabled={!reasonOk || voidIt.isPending} onClick={() => voidIt.mutate()}>{voidIt.isPending ? 'Voiding...' : 'Void sale'}</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}
