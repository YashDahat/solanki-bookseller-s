import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { toast } from 'sonner';
import { useMutation } from '@tanstack/react-query';
import { useCart } from '@/cart';
import { useAddresses } from '@/hooks/addressHooks';
import { usePickupOptions, useShopInfo } from '@/hooks/siteHooks';
import { siteService } from '@/services/siteService';
import { verifyPayment } from '@/services/paymentService';
import { loadRazorpay, openRazorpay } from '@/lib/razorpay';
import type { QuoteResponse } from '@/types/order';
import type { BookOrderRequest } from '@/types/site';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { RadioGroup, RadioGroupItem } from '@/components/ui/radio-group';
import { inr } from '@/lib/format';

const COINS = 'loyalty.coins';
const DELIVERY = 'site.delivery';
const HOLD = 'HOLD_2H';

/** Book checkout: how would you like it (pickup or Pune delivery), then UPI. Uses the site's order wrapper so details are saved and validated. */
export default function CheckoutPage() {
  const { cartItems, clearCart } = useCart();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const wantsHold = params.get('hold') === '1';
  const { data: opts } = usePickupOptions();
  const { data: shop } = useShopInfo();
  const { data: addresses } = useAddresses();

  const [fulfilment, setFulfilment] = useState<'PICKUP' | 'DELIVERY'>('PICKUP');
  const [pickupDate, setPickupDate] = useState('');
  const [pickupWindow, setPickupWindow] = useState('');
  const [addressId, setAddressId] = useState<number | null>(null);
  const [wa, setWa] = useState('');
  const [gift, setGift] = useState('');
  const [useCoins, setUseCoins] = useState(false);
  const [quote, setQuote] = useState<QuoteResponse | null>(null);
  const [touched, setTouched] = useState(false);

  const bookLines = useMemo(() => cartItems.filter((i) => String(i.id).startsWith('BOOK:')), [cartItems]);
  const otherLines = cartItems.length - bookLines.length;
  const items = useMemo(() => bookLines.map((i) => ({ itemType: 'BOOK' as const, itemId: Number(String(i.id).split(':')[1]), quantity: i.quantity })), [bookLines]);

  useEffect(() => { if (addressId == null && addresses?.length) setAddressId((addresses.find((a) => a.isDefault) ?? addresses[0]).id); }, [addresses, addressId]);
  useEffect(() => { if (!pickupDate && opts?.dates.length) setPickupDate(opts.dates[0].date); }, [opts, pickupDate]);

  const today = opts?.dates.find((d) => d.date === pickupDate)?.today ?? false;
  const windows = (opts?.windows ?? []).filter((w) => !w.todayOnly || today);
  useEffect(() => { if (pickupWindow && !windows.some((w) => w.code === pickupWindow)) setPickupWindow(''); }, [windows, pickupWindow]);
  // "Hold for 2 hours" from a book page: preselect today's 2-hour corridor hold when the stall offers it today.
  const [holdApplied, setHoldApplied] = useState(false);
  useEffect(() => {
    if (!wantsHold || holdApplied || !opts) return;
    const t = opts.dates.find((d) => d.today);
    if (t && opts.windows.some((w) => w.code === HOLD)) { setFulfilment('PICKUP'); setPickupDate(t.date); setPickupWindow(HOLD); }
    setHoldApplied(true);
  }, [wantsHold, holdApplied, opts]);

  useEffect(() => {
    if (items.length === 0) return;
    let live = true;
    siteService.quoteBookOrder({ items, fulfilment, addressId: fulfilment === 'DELIVERY' ? addressId : null }).then((q) => { if (live) setQuote(q); }).catch(() => { if (live) setQuote(null); });
    return () => { live = false; };
  }, [items, fulfilment, addressId]);

  const coinOpt = quote?.options.find((o) => o.connectorId === COINS) ?? null;
  const delOpt = fulfilment === 'DELIVERY' ? quote?.options.find((o) => o.connectorId === DELIVERY) ?? null : null;
  const subtotal = bookLines.reduce((s, i) => s + i.unitPrice * i.quantity, 0);
  const total = subtotal + (delOpt?.amount ?? 0) + (useCoins && coinOpt ? coinOpt.amount : 0);

  const errors: string[] = [];
  if (fulfilment === 'PICKUP') { if (!pickupDate) errors.push('Choose a pickup date.'); if (!pickupWindow) errors.push('Choose a pickup time.'); }
  if (fulfilment === 'DELIVERY') {
    const a = addresses?.find((x) => x.id === addressId);
    if (!a) errors.push('Choose a delivery address.');
    else if (!new RegExp(`^${opts?.deliveryPinPrefix ?? '411'}\\d{3}$`).test(a.pincode ?? '')) errors.push('We deliver within Pune (PIN 411xxx).');
  }
  if (wa && !/^[6-9]\d{9}$/.test(wa)) errors.push('WhatsApp number: 10 digits starting 6–9.');
  if (gift.length > 200) errors.push('Gift note: up to 200 characters.');

  const place = useMutation({
    mutationFn: async () => {
      const req: BookOrderRequest = {
        items, fulfilment, whatsappPhone: wa || null, giftNote: gift.trim() || null,
        ...(fulfilment === 'PICKUP' ? { pickupDate, pickupWindow } : { addressId }),
        connectorSelections: useCoins && coinOpt ? { [COINS]: coinOpt.code } : {},
      };
      const { order } = await siteService.placeBookOrder(req);
      if (order.payment) {
        if (order.payment.gatewayKeyId === 'demo_key') {
          await verifyPayment({ gatewayOrderId: order.payment.gatewayOrderId, gatewayPaymentId: `demo_pay_${order.payment.gatewayOrderId}`, signature: 'demo_signature' });
          clearCart(); toast.success('Payment successful (demo mode)');
        } else if (await loadRazorpay()) {
          try {
            const r = await openRazorpay({ keyId: order.payment.gatewayKeyId, orderId: order.payment.gatewayOrderId, amount: order.payment.amount, currency: order.payment.currency, name: 'Solanki Booksellers', description: order.orderNumber });
            await verifyPayment({ gatewayOrderId: r.razorpay_order_id, gatewayPaymentId: r.razorpay_payment_id, signature: r.razorpay_signature });
            clearCart(); toast.success('Payment successful');
          } catch { toast.message('Payment not completed. You can find your order in My account.'); }
        } else toast.error('Could not load the payment SDK');
      } else { clearCart(); toast.success('Order placed'); }
      return order.id;
    },
    onSuccess: (id) => navigate(`/orders/${id}`),
  });

  const submit = () => { setTouched(true); if (errors.length === 0) place.mutate(); };
  const bad = touched && errors.length > 0;

  if (cartItems.length === 0) return (
    <div className="page page--narrow paper-card p-6"><p>Your bag is empty.</p><Button asChild className="mt-3"><Link to="/books">Find a book</Link></Button><p className="mt-3 text-sm">Need help? <Link className="underline" to="/support">Support</Link></p></div>
  );
  if (otherLines > 0) return (
    <div className="page page--narrow paper-card space-y-3 p-6"><p>Your bag has items that are not books. Clear it and add books again.</p><Button onClick={clearCart}>Clear bag</Button></div>
  );

  return (
    <div className="page page--narrow space-y-6">
      <h1 className="font-display h-section text-primary">How would you like it?</h1>
      {bad && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errors.map((m) => <li key={m}>{m}</li>)}</ul></div>}

      <section className="paper-card space-y-4 p-5" aria-labelledby="ful">
        <h2 id="ful" className="text-lg font-semibold">Collect or deliver</h2>
        <RadioGroup value={fulfilment} onValueChange={(v) => setFulfilment(v as 'PICKUP' | 'DELIVERY')}>
          <div className="flex items-center gap-2"><RadioGroupItem value="PICKUP" id="fp" /><Label htmlFor="fp">Pick up at the stall (opposite SGS Mall)</Label></div>
          {(opts?.deliveryEnabled ?? shop?.deliveryEnabled) !== false && <div className="flex items-center gap-2"><RadioGroupItem value="DELIVERY" id="fd" /><Label htmlFor="fd">Delivery in Pune{opts ? (opts.deliveryFeeRupees > 0 ? ` (${inr(opts.deliveryFeeRupees)})` : ' (free)') : ''}</Label></div>}
        </RadioGroup>

        {fulfilment === 'PICKUP' ? (
          <div className="grid gap-4 sm:grid-cols-2">
            <div><Label htmlFor="pd">Pickup date</Label>
              <select id="pd" className={`h-10 w-full rounded-md border bg-background px-2 ${bad && !pickupDate ? 'border-destructive' : ''}`} value={pickupDate} onChange={(e) => setPickupDate(e.target.value)}>
                {(opts?.dates ?? []).map((d) => <option key={d.date} value={d.date}>{d.today ? 'Today' : d.day} · {d.date} ({d.open}–{d.close})</option>)}
              </select></div>
            <div><Label htmlFor="pw">Pickup time</Label>
              <select id="pw" className={`h-10 w-full rounded-md border bg-background px-2 ${bad && !pickupWindow ? 'border-destructive' : ''}`} value={pickupWindow} onChange={(e) => setPickupWindow(e.target.value)}>
                <option value="">Select…</option>{windows.map((w) => <option key={w.code} value={w.code}>{w.label}</option>)}
              </select></div>
            <p className="text-sm text-muted-foreground sm:col-span-2">Monday is closed. Anand confirms your books are set aside before the stamp turns to “Books set aside”.</p>
          </div>
        ) : (
          <div className="space-y-2">
            {addresses && addresses.length > 0 ? (
              <RadioGroup value={addressId != null ? String(addressId) : ''} onValueChange={(v) => setAddressId(Number(v))}>
                {addresses.map((a) => <div key={a.id} className="flex items-start gap-2"><RadioGroupItem value={String(a.id)} id={`a${a.id}`} className="mt-1" /><Label htmlFor={`a${a.id}`} className="font-normal"><span className="font-medium">{a.label ?? 'Address'}</span><span className="block text-sm text-muted-foreground">{[a.line1, a.line2, a.city, a.pincode].filter(Boolean).join(', ')}</span></Label></div>)}
              </RadioGroup>
            ) : <p className="text-sm">No saved address yet. <Link className="underline" to="/account">Add one in My account</Link>, then come back.</p>}
            <p className="text-sm text-muted-foreground">We deliver within Pune (PIN 411xxx).</p>
          </div>
        )}

        <div className="grid gap-4 sm:grid-cols-2">
          <div><Label htmlFor="wa">WhatsApp number for updates (optional)</Label><Input id="wa" type="tel" inputMode="numeric" maxLength={10} value={wa} onChange={(e) => setWa(e.target.value.replace(/\D/g, ''))} className={bad && wa && !/^[6-9]\d{9}$/.test(wa) ? 'border-destructive' : ''} /></div>
          <div className="sm:col-span-2"><Label htmlFor="gn">Gift note (optional)</Label><Textarea id="gn" maxLength={200} value={gift} onChange={(e) => setGift(e.target.value)} /></div>
        </div>
      </section>

      <section className="paper-card space-y-2 p-5" aria-labelledby="sum">
        <h2 id="sum" className="text-lg font-semibold">Your bag</h2>
        {bookLines.map((i) => <div key={String(i.id)} className="flex justify-between"><span>{i.name} × {i.quantity}</span><span>{inr(i.unitPrice * i.quantity)}</span></div>)}
        <div className="flex justify-between border-t pt-2 text-muted-foreground"><span>Subtotal</span><span>{inr(subtotal)}</span></div>
        {delOpt && <div className="flex justify-between text-muted-foreground"><span>{delOpt.label}</span><span>{delOpt.amount > 0 ? inr(delOpt.amount) : 'Free'}</span></div>}
        {coinOpt && (
          <label className="flex items-center justify-between rounded border p-3" htmlFor="uc"><span>{coinOpt.label}{coinOpt.detail ? <span className="text-muted-foreground"> · {coinOpt.detail}</span> : null}</span><input id="uc" type="checkbox" className="h-5 w-5" checked={useCoins} onChange={(e) => setUseCoins(e.target.checked)} /></label>
        )}
        <div className="flex justify-between pt-1 text-lg font-semibold"><span>Total</span><span data-testid="checkout-total">{inr(total)}</span></div>
        <p className="text-sm text-muted-foreground">Pay by UPI (PhonePe, Google Pay, Paytm) or card on the next step. No hidden fees.</p>
      </section>

      <Button size="lg" className="w-full" disabled={place.isPending || (touched && errors.length > 0)} onClick={submit} data-testid="place-order">{place.isPending ? 'Placing…' : 'Place order & pay by UPI'}</Button>
      <p className="text-sm">Questions before you pay? <Link className="underline" to="/support">Support</Link> · <Link className="underline" to="/account">My account</Link></p>
    </div>
  );
}

