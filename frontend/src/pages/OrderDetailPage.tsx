import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { toast } from 'sonner';
import { useCart } from '@/cart';
import { useCancelOrder, useOrder } from '@/hooks/orderHooks';
import { useBookOrderDetails, usePostRequestMessage, useRequestByOrder } from '@/hooks/siteHooks';
import FeedbackForm from '@/components/FeedbackForm';
import StampTimeline from '@/components/site/StampTimeline';
import RequestConversation from '@/components/site/RequestConversation';
import { TypographicCover } from '@/components/site/BookParts';
import { Button } from '@/components/ui/button';
import { Textarea } from '@/components/ui/textarea';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { inr, SHOP, waLink } from '@/lib/format';
import type { SiteBook } from '@/types/site';

const SUCCESS = ['COMPLETED', 'CLOSED'];

export default function OrderDetailPage() {
  const { id } = useParams<{ id: string }>();
  const orderId = id ? Number(id) : null;
  const { data: order, isLoading, isError } = useOrder(orderId);
  const cancel = useCancelOrder();
  const { addItem } = useCart();
  const isBook = order?.workflowCode === 'book_order';
  const isReq = order?.workflowCode === 'reader_request';
  const { data: details } = useBookOrderDetails(orderId, isBook);
  const { data: req } = useRequestByOrder(orderId, isReq);
  const post = usePostRequestMessage(req?.id ?? null, orderId);
  const [confirming, setConfirming] = useState(false);
  const [reason, setReason] = useState('');

  if (isLoading) return <p className="page page--narrow">Loading…</p>;
  if (isError || !order) return <div className="page page--narrow"><p>Order not found.</p><Button asChild variant="link" className="px-0"><Link to="/orders">Back to orders</Link></Button></div>;

  const done = SUCCESS.includes(order.currentStageCode ?? '');
  const addPick = (b: SiteBook) => addItem({ id: `BOOK:${b.id}`, name: b.title, unitPrice: b.priceRupees, imageUrl: b.coverImageUrl ?? null, metadata: { itemType: 'BOOK', itemId: b.id } });
  const picks = (req?.picks ?? []).filter((p) => p.book.orderable);

  return (
    <div className="page page--narrow space-y-6">
      <div>
        <Button asChild variant="link" className="px-0 text-muted-foreground">
          <Link to={isReq ? '/ask-anand?tab=mine' : '/orders'}>{isReq ? '← My requests' : '← My orders'}</Link>
        </Button>
        <h1 className="font-display h-section text-primary">{isReq ? 'Your request to Anand' : 'Your books'}</h1>
        <p className="text-muted-foreground">{order.orderNumber}{order.paymentState === 'AWAITING_PAYMENT' && ' · payment pending'}</p>
      </div>

      <section className="paper-card p-5" aria-labelledby="prog"><h2 id="prog" className="mb-4 text-lg font-semibold">Progress</h2><StampTimeline workflowCode={order.workflowCode} currentStageCode={order.currentStageCode} /></section>

      {isReq && req && (
        <section className="paper-card space-y-4 p-5" aria-labelledby="rep">
          <div>
            <h2 id="rep" className="text-lg font-semibold">Your conversation with Anand</h2>
            {req.open && (
              <p className="text-sm text-muted-foreground">
                {req.awaitingAnand
                  ? 'Anand reads every message himself. Expect a reply by 11 AM on the next opening day. We are closed on Mondays.'
                  : 'Anand has replied. Answer his question or ask him anything else below.'}
              </p>
            )}
          </div>
          <RequestConversation request={req} perspective="READER" onSend={(b) => post.mutateAsync(b)} sending={post.isPending} />
          {picks.length > 0 && (
            <div className="space-y-3 border-t pt-4">
              <h3 className="font-semibold">Anand’s picks for you</h3>
              <ul className="grid gap-4 sm:grid-cols-2">{picks.map((p) => (
                <li key={p.book.id} className="flex gap-3"><div className="w-20 shrink-0"><TypographicCover book={p.book} /></div>
                  <div><Link className="font-semibold underline" to={`/books/${p.book.slug}`}>{p.book.title}</Link><p className="text-sm text-muted-foreground">{p.book.author} · {inr(p.book.priceRupees)}</p>{p.note && <p className="text-sm italic">{p.note}</p>}
                    <Button size="sm" className="mt-1" onClick={() => { addPick(p.book); toast.success('Added to your bag'); }}>Add to bag</Button></div></li>))}</ul>
              <Button variant="outline" onClick={() => { picks.forEach((p) => addPick(p.book)); toast.success('All picks added to your bag'); }}>Add all to bag</Button>
            </div>
          )}
        </section>
      )}

      <section className="paper-card space-y-2 p-5" aria-labelledby="its">
        <h2 id="its" className="text-lg font-semibold">{isReq ? 'Request' : 'Books'}</h2>
        {order.items.map((it, i) => <div key={i} className="flex justify-between gap-3"><span>{it.name} × {it.quantity}</span><span>{it.unitPrice > 0 ? inr(it.unitPrice * it.quantity) : 'Free'}</span></div>)}
        {order.adjustments.map((a, i) => <div key={i} className="flex justify-between gap-3 text-muted-foreground"><span>{a.label}</span><span>{a.amount === 0 ? 'Free' : inr(a.amount)}</span></div>)}
        {order.total > 0 && <div className="flex justify-between border-t pt-2 font-semibold"><span>Total</span><span>{inr(order.total)}</span></div>}
        {details && (
          <p className="border-t pt-2 text-sm">{details.fulfilment === 'PICKUP' ? `Pickup at the stall on ${details.pickupDate}, ${details.pickupWindowLabel ?? details.pickupWindow}.` : `Delivery to PIN ${details.deliveryPincode ?? ''}.`}{details.giftNote ? ` Gift note: “${details.giftNote}”` : ''}</p>
        )}
        {order.refundAmount != null && order.refundAmount > 0 && <p className="text-sm">Refund of {inr(order.refundAmount)} is {order.paymentState === 'REFUNDED' ? 'complete' : 'being processed'}.</p>}
      </section>

      {done && !order.feedbackSubmitted && <FeedbackForm orderId={order.id} />}
      {done && (
        <section className="paper-card space-y-2 p-5">
          <h2 className="text-lg font-semibold">{isReq ? 'Were these good picks?' : 'Happy reading'}</h2>
          <p className="text-sm text-muted-foreground">Feedback earns coins whatever you rate, glowing or critical.</p>
          <Button asChild variant="outline"><a href={SHOP.googleReview} target="_blank" rel="noopener noreferrer">Review us on Google</a></Button>
        </section>
      )}

      <div className="flex flex-wrap gap-3">
        {order.cancellable && <Button variant="destructive" onClick={() => setConfirming(true)}>{isReq ? 'Withdraw request' : 'Cancel order'}</Button>}
        <Button asChild variant="outline"><a href={waLink(`Hi Anand, about my order ${order.orderNumber}`)} target="_blank" rel="noopener noreferrer">WhatsApp the stall</a></Button>
        <Button asChild variant="outline"><Link to="/support">Need help with this order?</Link></Button>
        <Button asChild variant="outline"><Link to="/account">My account</Link></Button>
      </div>

      <Dialog open={confirming} onOpenChange={setConfirming}>
        <DialogContent>
          <DialogHeader><DialogTitle>{isReq ? 'Withdraw this request?' : 'Cancel this order?'}</DialogTitle>
            <DialogDescription>{order.refundPreview != null && order.refundPreview > 0 ? `Full refund of ${inr(order.refundPreview)} to your original payment method.` : 'Nothing was charged, so no refund applies.'}</DialogDescription></DialogHeader>
          <Textarea placeholder="Reason (optional)" value={reason} onChange={(e) => setReason(e.target.value)} />
          <DialogFooter><Button variant="outline" onClick={() => setConfirming(false)}>Keep it</Button>
            <Button variant="destructive" disabled={cancel.isPending} onClick={() => cancel.mutate({ id: order.id, reason: reason.trim() }, { onSuccess: () => setConfirming(false) })}>{cancel.isPending ? 'Working…' : 'Confirm'}</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}
