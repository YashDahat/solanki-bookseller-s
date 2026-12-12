import { useState } from 'react';
import { Check, Download, MessageCircle, RefreshCw, Send, Star, X } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Badge } from '@/components/ui/badge';
import { Switch } from '@/components/ui/switch';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { withToast } from '@/lib/apiToast';
import { productsDeskService } from '@/services/productsDeskService';
import type { RestockLine, RestockOrder, Supplier } from '@/types/productsDesk';

const STATUS = { DRAFT: 'Waiting for your review', APPROVED: 'Approved, ready to send', SENT: 'Sent', CANCELLED: 'Cancelled' } as const;
const when = (iso?: string | null) => (iso ? new Date(iso).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Kolkata' }) : '');
const rupee = (n?: number | null) => (n == null ? null : `₹${Number(n).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`);

/** Quick switch: which supplier this title is ordered from (its known sources first, then every other supplier). */
function SupplierSwitch({ order, line, suppliers, pending, onMove }: {
  order: RestockOrder; line: RestockLine; suppliers: Supplier[]; pending: boolean; onMove: (supplierId: number) => void;
}) {
  const known = line.sources ?? [];
  const knownIds = new Set(known.map((s) => s.supplierId));
  const others = suppliers.filter((s) => s.active && !knownIds.has(s.id));
  const id = `rs-${line.id}`;
  return (
    <span className="block w-full sm:w-64">
      <label className="sr-only" htmlFor={id}>Order {line.title} from</label>
      <select id={id} className="h-9 w-full rounded-md border bg-background px-2 text-sm" disabled={pending}
        value={order.supplierId == null ? '' : String(order.supplierId)}
        onChange={(e) => { if (e.target.value) onMove(Number(e.target.value)); }}>
        {order.supplierId == null && <option value="">Choose a supplier…</option>}
        {known.length > 0 && (
          <optgroup label="Bought from before">
            {known.map((s) => (
              <option key={s.supplierId} value={s.supplierId}>
                {s.preferred ? '★ ' : ''}{s.supplierName}{s.publisherName ? ` · ${s.publisherName}` : ''}{s.lastUnitRate != null ? ` · ${rupee(s.lastUnitRate)}` : ''}
              </option>
            ))}
          </optgroup>
        )}
        {others.length > 0 && (
          <optgroup label="Other suppliers">
            {others.map((s) => <option key={s.id} value={s.id}>{s.supplierName}{s.marketArea ? ` (${s.marketArea})` : ''}</option>)}
          </optgroup>
        )}
      </select>
    </span>
  );
}

function OrderCard({ order, suppliers, onChanged }: { order: RestockOrder; suppliers: Supplier[]; onChanged: () => void }) {
  const [qty, setQty] = useState<Record<number, string>>({});
  const [cancel, setCancel] = useState(false);
  const [remember, setRemember] = useState(false);
  const draft = order.status === 'DRAFT';
  const edits = order.lines.filter((l) => qty[l.id] !== undefined && qty[l.id] !== String(l.orderQty));
  const badQty = Object.values(qty).some((v) => !/^\d+$/.test(v) || Number(v) > 500);
  const title = order.supplierName ?? 'No supplier yet';
  const poName = `PO-${order.batchDate.replace(/-/g, '')}-${order.id}.xlsx`;
  const saveEdits = () => productsDeskService.updateRestockLines(order.id, edits.map((l) => ({ lineId: l.id, orderQty: Number(qty[l.id]) })));
  const canSwitch = draft && suppliers.length > 0;

  const save = useMutation({ mutationFn: () => withToast(saveEdits(), 'Quantities saved'), onSuccess: () => { setQty({}); onChanged(); } });
  const approve = useMutation({
    mutationFn: async () => { if (edits.length) await saveEdits(); return withToast(productsDeskService.approveRestock(order.id), 'Order approved'); },
    onSuccess: () => { setQty({}); onChanged(); }, onError: onChanged,
  });
  const move = useMutation({
    mutationFn: async ({ line, supplierId }: { line: RestockLine; supplierId: number }) => {
      // Keep unsaved quantity edits on this card before the line leaves it.
      if (edits.length && !badQty) { await saveEdits(); setQty({}); }
      const name = suppliers.find((s) => s.id === supplierId)?.supplierName ?? 'the new supplier';
      return withToast(productsDeskService.moveRestockLine(order.id, line.id, supplierId, remember),
        remember ? `${line.title} moved to ${name} (now preferred)` : `${line.title} moved to ${name}`);
    },
    onSuccess: onChanged, onError: onChanged,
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
    <article className="min-w-0 space-y-3 rounded border bg-card p-4" aria-label={`Restock order for ${title}`}>
      <header className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h3 className="text-lg font-semibold">{title}{order.supplierArea ? <span className="font-normal text-muted-foreground"> · {order.supplierArea}</span> : null}</h3>
          <p className="text-sm text-muted-foreground">{order.lineCount} titles · {order.totalCopies} copies · built {when(order.generatedAt)} ({order.generatedBy === 'NIGHTLY' ? '9 PM closing run' : 'by hand'})</p>
        </div>
        <Badge variant={draft ? 'default' : 'secondary'}>{STATUS[order.status]}</Badge>
      </header>
      {order.supplierId == null && order.status !== 'CANCELLED' && (
        <p role="note" className="rounded border border-amber-500/60 bg-amber-500/10 p-2 text-sm">These books have no preferred distributor. Pick one per book below, or set it in the Stock matrix (⋮ → Publishers &amp; distributors).</p>
      )}
      {badQty && <p role="alert" className="rounded border border-destructive bg-destructive/10 p-2 text-sm text-destructive">Quantities must be whole numbers from 0 to 500 (0 removes the line).</p>}
      {canSwitch && (
        <label className="flex items-center justify-between gap-3 text-sm">
          <span>When I switch a book’s supplier, also make it the preferred distributor for future orders</span>
          <Switch checked={remember} onCheckedChange={setRemember} />
        </label>
      )}
      <ul className="divide-y rounded border">
        {order.lines.map((l) => {
          const v = qty[l.id] ?? String(l.orderQty);
          const invalid = !/^\d+$/.test(v) || Number(v) > 500;
          const alternatives = (l.sources ?? []).filter((s) => s.supplierId !== order.supplierId).length;
          return (
            <li key={l.id} className="flex flex-wrap items-center justify-between gap-2 p-2">
              <span className="min-w-0 flex-1"><span className="block truncate font-medium">{l.title}</span>
                <span className="block text-xs text-muted-foreground">{l.isbn13 ?? 'no ISBN'} · {l.onHand} on hand · {l.soldLast7} sold in 7 days · suggested {l.suggestedQty}</span>
                {(l.publisherName || l.lastUnitRate != null || alternatives > 0) && (
                  <span className="flex flex-wrap items-center gap-1 text-xs text-muted-foreground">
                    {l.publisherName && <span>{l.publisherName}</span>}
                    {l.lastUnitRate != null && <span>· last {rupee(l.lastUnitRate)}/copy</span>}
                    {(l.sources ?? []).some((s) => s.preferred && s.supplierId === order.supplierId) && <span className="inline-flex items-center">· <Star size={12} className="mx-1" aria-hidden="true" />preferred</span>}
                    {alternatives > 0 && <span>· {alternatives} other source{alternatives === 1 ? '' : 's'}</span>}
                  </span>
                )}
              </span>
              {canSwitch && <SupplierSwitch order={order} line={l} suppliers={suppliers} pending={move.isPending} onMove={(supplierId) => move.mutate({ line: l, supplierId })} />}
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
        {draft && <Button disabled={badQty || approve.isPending || order.supplierId == null} onClick={() => approve.mutate()}><Check size={18} className="mr-2" />{approve.isPending ? 'Approving…' : 'Approve'}</Button>}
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

/** Restock hub: nightly demand-based purchase orders grouped by each book's preferred distributor, reviewed and sent from here. */
export default function RestockHub() {
  const qc = useQueryClient();
  const { data: orders } = useQuery({ queryKey: ['restock-orders'], queryFn: productsDeskService.restockOrders });
  const { data: status } = useQuery({ queryKey: ['desk-status'], queryFn: productsDeskService.status });
  const { data: suppliers } = useQuery({ queryKey: ['suppliers'], queryFn: productsDeskService.suppliers });
  const changed = () => {
    qc.invalidateQueries({ queryKey: ['restock-orders'] });
    qc.invalidateQueries({ queryKey: ['desk-status'] });
    qc.invalidateQueries({ queryKey: ['book-sources'] });
    qc.invalidateQueries({ queryKey: ['supplier-links'] });
  };
  const build = useMutation({ mutationFn: () => withToast(productsDeskService.generateRestock(), 'Suggestions rebuilt'), onSuccess: changed });
  const open = (orders ?? []).filter((o) => o.status === 'DRAFT' || o.status === 'APPROVED');
  const past = (orders ?? []).filter((o) => o.status === 'SENT' || o.status === 'CANCELLED');

  return (
    <div className="space-y-6">
      <section className="space-y-3 rounded border bg-secondary p-4" aria-label="How restock works">
        <p>Every day at <strong>9:00 PM</strong> the desk looks at the last 7 days of counter sales, plans a week ahead with weekends counted 1.5×, adds each book’s low-stock level, and groups what to order by each book’s <strong>preferred distributor</strong>. Switch a book to another distributor it has come from if needed, then approve and send each sheet.</p>
        {status && <p className="text-sm text-muted-foreground">Next run: {when(status.nextRestockRun)}</p>}
        <div className="flex flex-wrap gap-2">
          <Button disabled={build.isPending} onClick={() => build.mutate()}><RefreshCw size={18} className="mr-2" />{build.isPending ? 'Working…' : 'Rebuild suggestions now'}</Button>
          {status?.reviewWhatsappUrl && <Button asChild variant="outline"><a href={status.reviewWhatsappUrl} target="_blank" rel="noopener noreferrer"><MessageCircle size={18} className="mr-2" />Send review card to my WhatsApp</a></Button>}
        </div>
      </section>
      {open.length === 0 ? <p className="text-muted-foreground">Nothing to order right now.</p> : (
        <div className="grid gap-4 xl:grid-cols-2">{open.map((o) => <OrderCard key={`${o.id}-${o.status}`} order={o} suppliers={suppliers ?? []} onChanged={changed} />)}</div>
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
