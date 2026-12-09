import { useState } from 'react';
import { Check, Download, MessageCircle, RefreshCw, Send, X } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Badge } from '@/components/ui/badge';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { withToast } from '@/lib/apiToast';
import { productsDeskService } from '@/services/productsDeskService';
import type { RestockOrder } from '@/types/productsDesk';

const STATUS = { DRAFT: 'Waiting for your review', APPROVED: 'Approved, ready to send', SENT: 'Sent', CANCELLED: 'Cancelled' } as const;
const when = (iso?: string | null) => (iso ? new Date(iso).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Kolkata' }) : '');

function OrderCard({ order, onChanged }: { order: RestockOrder; onChanged: () => void }) {
  const [qty, setQty] = useState<Record<number, string>>({});
  const [cancel, setCancel] = useState(false);
  const draft = order.status === 'DRAFT';
  const edits = order.lines.filter((l) => qty[l.id] !== undefined && qty[l.id] !== String(l.orderQty));
  const badQty = Object.values(qty).some((v) => !/^\d+$/.test(v) || Number(v) > 500);
  const title = order.supplierName ?? 'No supplier yet';
  const poName = `PO-${order.batchDate.replace(/-/g, '')}-${order.id}.xlsx`;
  const saveEdits = () => productsDeskService.updateRestockLines(order.id, edits.map((l) => ({ lineId: l.id, orderQty: Number(qty[l.id]) })));

  const save = useMutation({ mutationFn: () => withToast(saveEdits(), 'Quantities saved'), onSuccess: () => { setQty({}); onChanged(); } });
  const approve = useMutation({
    mutationFn: async () => { if (edits.length) await saveEdits(); return withToast(productsDeskService.approveRestock(order.id), 'Order approved'); },
    onSuccess: () => { setQty({}); onChanged(); }, onError: onChanged,
  });
  const download = useMutation({ mutationFn: () => productsDeskService.downloadRestockXlsx(order.id, poName) });
  const sendWa = useMutation({
    mutationFn: async () => {
      // Open WhatsApp first (keeps the tap as the user gesture), then save the Excel sheet to attach.
      if (order.supplierWhatsappUrl) window.open(order.supplierWhatsappUrl, '_blank', 'noopener,noreferrer');
      await productsDeskService.downloadRestockXlsx(order.id, poName);
    },
  });
  const sent = useMutation({ mutationFn: () => withToast(productsDeskService.markRestockSent(order.id), 'Marked as sent'), onSuccess: onChanged });
  const drop = useMutation({ mutationFn: () => withToast(productsDeskService.cancelRestock(order.id), 'Order cancelled'), onSuccess: () => { setCancel(false); onChanged(); } });

  return (
    <article className="space-y-3 rounded border bg-card p-4" aria-label={`Restock order for ${title}`}>
      <header className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h3 className="text-lg font-semibold">{title}{order.supplierArea ? <span className="font-normal text-muted-foreground"> · {order.supplierArea}</span> : null}</h3>
          <p className="text-sm text-muted-foreground">{order.lineCount} titles · {order.totalCopies} copies · built {when(order.generatedAt)} ({order.generatedBy === 'NIGHTLY' ? '9 PM closing run' : 'by hand'})</p>
        </div>
        <Badge variant={draft ? 'default' : 'secondary'}>{STATUS[order.status]}</Badge>
      </header>
      {order.supplierId == null && order.status !== 'CANCELLED' && (
        <p role="note" className="rounded border border-amber-500/60 bg-amber-500/10 p-2 text-sm">These books have no supplier. Set one in the Stock matrix (⋮ → Set supplier), then rebuild.</p>
      )}
      {badQty && <p role="alert" className="rounded border border-destructive bg-destructive/10 p-2 text-sm text-destructive">Quantities must be whole numbers from 0 to 500 (0 removes the line).</p>}
      <ul className="divide-y rounded border">
        {order.lines.map((l) => {
          const v = qty[l.id] ?? String(l.orderQty);
          const invalid = !/^\d+$/.test(v) || Number(v) > 500;
          return (
            <li key={l.id} className="flex flex-wrap items-center justify-between gap-2 p-2">
              <span className="min-w-0 flex-1"><span className="block truncate font-medium">{l.title}</span>
                <span className="text-xs text-muted-foreground">{l.isbn13 ?? 'no ISBN'} · {l.onHand} on hand · {l.soldLast7} sold in 7 days · suggested {l.suggestedQty}</span></span>
              {draft ? (
                <span className="w-20"><label className="sr-only" htmlFor={`rq-${l.id}`}>Copies to order of {l.title}</label>
                  <Input id={`rq-${l.id}`} inputMode="numeric" value={v} onChange={(e) => setQty({ ...qty, [l.id]: e.target.value.replace(/\D/g, '') })} className={invalid ? 'border-destructive focus-visible:ring-destructive' : ''} /></span>
              ) : <span className="w-20 text-right font-semibold">× {l.orderQty}</span>}
            </li>
          );
        })}
      </ul>
      <div className="flex flex-wrap gap-2">
        {draft && edits.length > 0 && <Button variant="outline" disabled={badQty || save.isPending} onClick={() => save.mutate()}>Save quantities</Button>}
        {draft && <Button disabled={badQty || approve.isPending} onClick={() => approve.mutate()}><Check size={18} className="mr-2" />{approve.isPending ? 'Approving…' : 'Approve'}</Button>}
        {order.status !== 'CANCELLED' && <Button variant="outline" disabled={download.isPending} onClick={() => download.mutate()}><Download size={18} className="mr-2" />Excel sheet</Button>}
        {order.status === 'APPROVED' && (order.supplierWhatsappUrl
          ? <Button onClick={() => sendWa.mutate()}><Send size={18} className="mr-2" />Send on WhatsApp</Button>
          : <span className="self-center text-sm text-muted-foreground">{order.supplierId == null ? 'Choose a supplier to send.' : 'Add the supplier’s WhatsApp number to send from here.'}</span>)}
        {order.status === 'APPROVED' && order.supplierId != null && <Button variant="outline" disabled={sent.isPending} onClick={() => sent.mutate()}>Mark as sent</Button>}
        {(draft || order.status === 'APPROVED') && <Button variant="ghost" onClick={() => setCancel(true)}><X size={18} className="mr-2" />Cancel order</Button>}
      </div>
      <ConfirmDialog open={cancel} onOpenChange={setCancel} title="Cancel this order?" description={`Nothing is sent to ${title}. Tonight’s run will suggest these books again if they are still low.`}
        confirmLabel="Cancel order" cancelLabel="Keep" pendingLabel="Cancelling…" pending={drop.isPending} destructive onConfirm={() => drop.mutate()} />
    </article>
  );
}

/** Restock hub: nightly demand-based purchase orders grouped by supplier, reviewed and sent from here. */
export default function RestockHub() {
  const qc = useQueryClient();
  const { data: orders } = useQuery({ queryKey: ['restock-orders'], queryFn: productsDeskService.restockOrders });
  const { data: status } = useQuery({ queryKey: ['desk-status'], queryFn: productsDeskService.status });
  const changed = () => { qc.invalidateQueries({ queryKey: ['restock-orders'] }); qc.invalidateQueries({ queryKey: ['desk-status'] }); };
  const build = useMutation({ mutationFn: () => withToast(productsDeskService.generateRestock(), 'Suggestions rebuilt'), onSuccess: changed });
  const open = (orders ?? []).filter((o) => o.status === 'DRAFT' || o.status === 'APPROVED');
  const past = (orders ?? []).filter((o) => o.status === 'SENT' || o.status === 'CANCELLED');

  return (
    <div className="space-y-6">
      <section className="space-y-3 rounded border bg-secondary p-4" aria-label="How restock works">
        <p>Every day at <strong>9:00 PM</strong> the desk looks at the last 7 days of counter sales, plans a week ahead with weekends counted 1.5×, adds each book’s low-stock level, and groups what to order by supplier. Review, approve, then send each sheet.</p>
        {status && <p className="text-sm text-muted-foreground">Next run: {when(status.nextRestockRun)}</p>}
        <div className="flex flex-wrap gap-2">
          <Button disabled={build.isPending} onClick={() => build.mutate()}><RefreshCw size={18} className="mr-2" />{build.isPending ? 'Working…' : 'Rebuild suggestions now'}</Button>
          {status?.reviewWhatsappUrl && <Button asChild variant="outline"><a href={status.reviewWhatsappUrl} target="_blank" rel="noopener noreferrer"><MessageCircle size={18} className="mr-2" />Send review card to my WhatsApp</a></Button>}
        </div>
      </section>
      {open.length === 0 ? <p className="text-muted-foreground">Nothing to order right now.</p> : (
        <div className="grid gap-4 xl:grid-cols-2">{open.map((o) => <OrderCard key={`${o.id}-${o.status}`} order={o} onChanged={changed} />)}</div>
      )}
      {past.length > 0 && (
        <section aria-labelledby="rh-past"><h2 id="rh-past" className="mb-2 text-lg font-semibold">Recent orders</h2>
          <ul className="divide-y rounded border bg-card">{past.map((o) => (
            <li key={o.id} className="flex flex-wrap justify-between gap-2 p-3"><span>{o.supplierName ?? 'No supplier'} · {o.lineCount} titles, {o.totalCopies} copies</span>
              <span className="text-sm text-muted-foreground">{STATUS[o.status]} {when(o.sentAt ?? o.generatedAt)}</span></li>))}</ul>
        </section>
      )}
    </div>
  );
}
