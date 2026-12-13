import { useEffect, useState } from 'react';
import { Camera, CreditCard, Minus, Plus, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import BarcodeScanner from '@/components/site/BarcodeScanner';
import BarcodeImageButton from '@/components/site/BarcodeImageButton';
import QrCode from '@/components/site/QrCode';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { withToast } from '@/lib/apiToast';
import { inr } from '@/lib/format';
import { loadRazorpay, openRazorpay, type RazorpayResult } from '@/lib/razorpay';
import { CORRIDOR_DISCOUNT_PERCENT } from '@/config/productsDesk';
import { siteService } from '@/services/siteService';
import { stockService } from '@/services/stockService';
import type { SiteBook } from '@/types/site';
import { PAY_LABEL, type CounterSale as Sale, type PayMethod } from '@/types/siteStock';
import '@/types/siteStock';

interface Line { book: SiteBook; qty: number }

/** A Razorpay step that stopped before any request failed (SDK not loaded, customer closed the modal). */
class PayStopped extends Error {}

/**
 * Camera counter checkout: scan ISBNs, apply the corridor discount, then take cash, UPI (QR, staff-confirmed) or
 * card/UPI through Razorpay (server-priced order, signature verified before the sale is recorded). Stock comes off
 * on completion.
 */
export default function CounterSale() {
  const qc = useQueryClient();
  const [q, setQ] = useState('');
  const [dq, setDq] = useState('');
  const [lines, setLines] = useState<Line[]>([]);
  const [scan, setScan] = useState(false);
  const [phone, setPhone] = useState('');
  const [corridor, setCorridor] = useState(false);
  const [upiOpen, setUpiOpen] = useState(false);
  const [done, setDone] = useState<Sale | null>(null);
  const { data: settings } = useQuery({ queryKey: ['shop-settings'], queryFn: siteService.shopSettings });

  useEffect(() => { const t = setTimeout(() => setDq(q.trim()), 250); return () => clearTimeout(t); }, [q]);
  const { data: results } = useQuery({ queryKey: ['desk-lookup', dq], queryFn: () => stockService.lookup(dq), enabled: dq.length >= 2 });

  const subtotal = lines.reduce((s, l) => s + l.book.priceRupees * l.qty, 0);
  const pct = corridor ? CORRIDOR_DISCOUNT_PERCENT : 0;
  const discount = Math.round((subtotal * pct) / 100);
  const total = subtotal - discount;
  const add = (book: SiteBook) => {
    setDone(null);
    setLines((ls) => {
      const i = ls.findIndex((l) => l.book.id === book.id);
      const have = book.stockTracked ? book.stockOnHand ?? 0 : Infinity;
      if (i >= 0) {
        if (ls[i].qty + 1 > have) { toast.warning(`Only ${have} left of ${book.title}`); return ls; }
        return ls.map((l, j) => (j === i ? { ...l, qty: l.qty + 1 } : l));
      }
      if (have < 1) { toast.warning(`${book.title} is out of stock`); return ls; }
      return [...ls, { book, qty: 1 }];
    });
    setQ('');
  };
  const change = (id: number, d: number) => setLines((ls) => ls.map((l) => {
    if (l.book.id !== id) return l;
    const have = l.book.stockTracked ? l.book.stockOnHand ?? 0 : Infinity;
    const n = l.qty + d;
    if (n > have) { toast.warning(`Only ${have} left`); return l; }
    return { ...l, qty: Math.max(1, n) };
  }));

  // Typing or scanning a full ISBN adds the book straight away.
  useEffect(() => {
    if (/^\d{10}$|^\d{13}$/.test(dq) && results && results.length === 1) add(results[0]);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [results, dq]);

  // A scan or an uploaded-image decode drops the ISBN into the search box; the lookup effect above then adds
  // the book when it's a single exact match, or the results list shows "No match" so the scanned code stays visible.
  const onScan = (code: string) => setQ(code);

  const phoneOk = !phone || /^[6-9]\d{9}$/.test(phone);
  const items = () => lines.map((l) => ({ bookId: l.book.id, quantity: l.qty }));
  const finish = (s: Sale) => {
    setDone(s); setLines([]); setPhone(''); setCorridor(false); setUpiOpen(false); setScan(false);
    ['admin-books', 'desk-summary', 'desk-sales', 'desk-status'].forEach((k) => qc.invalidateQueries({ queryKey: [k] }));
  };
  const sell = useMutation({
    mutationFn: (method: PayMethod) => withToast(stockService.createSale({ items: items(), paymentMethod: method, customerPhone: phone || undefined, discountPercent: pct || undefined }), 'Sale recorded'),
    onSuccess: finish,
    onError: () => setUpiOpen(false),
  });

  // Razorpay: the server opens the order at its own price, the customer pays in the hosted checkout, the server
  // verifies the signature and amount, and only then records the sale and takes the stock off.
  const payOnline = useMutation({
    mutationFn: async () => {
      const cart = items();
      const order = await stockService.razorpayOrder({ items: cart, discountPercent: pct || undefined });
      let paid: RazorpayResult;
      if (order.demo) {
        paid = { razorpay_order_id: order.gatewayOrderId, razorpay_payment_id: `demo_pay_${Date.now()}`, razorpay_signature: 'demo' };
      } else {
        if (!(await loadRazorpay())) throw new PayStopped('Razorpay did not load. Check the internet connection, or take cash or UPI.');
        try {
          paid = await openRazorpay({ keyId: order.keyId, orderId: order.gatewayOrderId, amount: order.amount, currency: order.currency, name: 'Solanki Booksellers', description: `Counter sale, ${inr(order.totalRupees)}` });
        } catch {
          throw new PayStopped('Payment cancelled. Nothing was sold.');
        }
      }
      return withToast(stockService.createSale({
        items: cart, paymentMethod: 'RAZORPAY', customerPhone: phone || undefined, discountPercent: pct || undefined,
        gatewayOrderId: paid.razorpay_order_id, gatewayPaymentId: paid.razorpay_payment_id, gatewaySignature: paid.razorpay_signature,
      }), order.demo ? 'Sale recorded (Razorpay demo mode: no money moved)' : 'Payment verified. Sale recorded.');
    },
    onSuccess: finish,
    onError: (e) => { if (e instanceof PayStopped) toast.message(e.message); },
  });
  const busy = sell.isPending || payOnline.isPending;

  const upiId = settings?.upiId;
  const upiUrl = upiId ? `upi://pay?pa=${upiId}&pn=${encodeURIComponent(settings?.upiPayeeName || 'Solanki Booksellers')}&am=${total}.00&cu=INR&tn=${encodeURIComponent('Books')}` : '';

  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <section className="space-y-3" aria-label="Find a book">
        <div className="flex flex-wrap gap-2">
          <div className="min-w-[12rem] flex-1"><Label htmlFor="cs-q" className="sr-only">Title, author or ISBN</Label>
            <Input id="cs-q" className="h-12" placeholder="Scan, or type title, author or ISBN" value={q} onChange={(e) => setQ(e.target.value)} autoComplete="off" inputMode="search" /></div>
          <BarcodeImageButton onDetect={onScan} className="h-12" />
          <Button variant={scan ? 'default' : 'outline'} className="h-12" onClick={() => setScan((s) => !s)} aria-pressed={scan}><Camera size={18} className="mr-2" />{scan ? 'Stop' : 'Scan'}</Button>
        </div>
        {scan && <BarcodeScanner onDetect={onScan} />}
        {dq.length >= 2 && (
          <ul className="divide-y rounded border bg-card">
            {(results ?? []).map((b) => (
              <li key={b.id}><button type="button" onClick={() => add(b)} className="flex min-h-[44px] w-full items-center justify-between gap-3 p-3 text-left hover:bg-accent">
                <span><span className="font-medium">{b.title}</span><span className="block text-sm text-muted-foreground">{b.author}{b.isbn13 ? ` · ${b.isbn13}` : ''}</span></span>
                <span className="shrink-0 text-right"><span className="block font-semibold">{inr(b.priceRupees)}</span><span className="text-xs text-muted-foreground">{b.stockTracked ? `${b.stockOnHand ?? 0} in stock` : 'not counted'}</span></span></button></li>
            ))}
            {results && results.length === 0 && <li className="p-3 text-muted-foreground">No match. Add it under Bill intake.</li>}
          </ul>
        )}
      </section>

      <section className="space-y-4" aria-label="Sale">
        {done && (
          <div role="status" className="rounded border border-[hsl(var(--evergreen))] bg-secondary p-4">
            <p className="text-lg font-semibold">Sale {done.saleNumber} recorded: {inr(done.totalRupees)} ({PAY_LABEL[done.paymentMethod] ?? done.paymentMethod}){done.discountRupees ? `, ${inr(done.discountRupees)} corridor discount` : ''}</p>
            {done.gatewayPaymentId && <p className="text-sm text-muted-foreground">Razorpay payment {done.gatewayPaymentId}</p>}
            {done.receiptWhatsappUrl && <Button asChild variant="outline" className="mt-2"><a href={done.receiptWhatsappUrl} target="_blank" rel="noopener noreferrer">Send WhatsApp receipt</a></Button>}
            <Button className="ml-2 mt-2" onClick={() => setDone(null)}>New sale</Button>
          </div>
        )}
        <h2 className="text-lg font-semibold">Current sale</h2>
        {lines.length === 0 ? <p className="text-muted-foreground">Scan or search to add books.</p> : (
          <ul className="divide-y rounded border bg-card">
            {lines.map((l) => (
              <li key={l.book.id} className="flex items-center justify-between gap-2 p-3">
                <span className="min-w-0"><span className="block truncate font-medium">{l.book.title}</span><span className="text-sm text-muted-foreground">{inr(l.book.priceRupees)} each</span></span>
                <span className="flex items-center gap-1">
                  <Button size="icon" variant="outline" aria-label="One fewer" disabled={busy} onClick={() => change(l.book.id, -1)}><Minus size={16} /></Button>
                  <span className="w-8 text-center" aria-live="polite">{l.qty}</span>
                  <Button size="icon" variant="outline" aria-label="One more" disabled={busy} onClick={() => change(l.book.id, 1)}><Plus size={16} /></Button>
                  <Button size="icon" variant="ghost" aria-label={`Remove ${l.book.title}`} disabled={busy} onClick={() => setLines((ls) => ls.filter((x) => x.book.id !== l.book.id))}><Trash2 size={16} /></Button>
                </span>
                <span className="w-20 text-right font-semibold">{inr(l.book.priceRupees * l.qty)}</span>
              </li>
            ))}
          </ul>
        )}
        <label className="flex min-h-[44px] items-center justify-between gap-3 rounded border bg-card px-3">
          <span>Corridor discount ({CORRIDOR_DISCOUNT_PERCENT}% off)</span>
          <Switch checked={corridor} onCheckedChange={setCorridor} disabled={busy} aria-label="Corridor discount" />
        </label>
        <dl className="space-y-1">
          {discount > 0 && <>
            <div className="flex justify-between text-muted-foreground"><dt>Subtotal</dt><dd>{inr(subtotal)}</dd></div>
            <div className="flex justify-between text-muted-foreground"><dt>Corridor discount</dt><dd>−{inr(discount)}</dd></div>
          </>}
          <div className="flex items-center justify-between text-xl font-semibold"><dt>Total</dt><dd data-testid="sale-total">{inr(total)}</dd></div>
        </dl>
        <div><Label htmlFor="cs-ph">Customer WhatsApp for a receipt (optional)</Label>
          <Input id="cs-ph" inputMode="numeric" maxLength={10} value={phone} onChange={(e) => setPhone(e.target.value.replace(/\D/g, ''))} className={!phoneOk ? 'border-destructive focus-visible:ring-destructive' : ''} />
          {!phoneOk && <p role="alert" className="mt-1 text-sm text-destructive">10 digits starting 6–9.</p>}</div>
        <div className="flex flex-wrap gap-3">
          <Button size="lg" disabled={lines.length === 0 || !phoneOk || busy} onClick={() => sell.mutate('CASH')}>Paid in cash</Button>
          <Button size="lg" variant="outline" disabled={lines.length === 0 || !phoneOk || busy} onClick={() => setUpiOpen(true)}>Pay by UPI QR</Button>
          <Button size="lg" variant="outline" disabled={lines.length === 0 || !phoneOk || busy || total < 1} onClick={() => payOnline.mutate()}>
            <CreditCard size={18} className="mr-2" />{payOnline.isPending ? 'Waiting for payment…' : 'Card / UPI via Razorpay'}</Button>
        </div>
        <p className="text-sm text-muted-foreground">Razorpay opens its own secure checkout for the exact total. The sale is saved and stock taken off only once Razorpay confirms the payment.</p>
      </section>

      <Dialog open={upiOpen} onOpenChange={setUpiOpen}>
        <DialogContent>
          <DialogHeader><DialogTitle>Pay {inr(total)} by UPI</DialogTitle>
            <DialogDescription>Ask the customer to scan this with PhonePe, Google Pay or Paytm. Tap “Payment received” only after the money shows in your UPI app.</DialogDescription></DialogHeader>
          {upiUrl ? <div className="flex justify-center"><QrCode text={upiUrl} label={`UPI QR code for ${inr(total)}`} /></div>
            : <p role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive">No UPI ID is set yet. Add it under Shop settings, or take cash or Razorpay.</p>}
          <DialogFooter><Button variant="outline" onClick={() => setUpiOpen(false)}>Cancel</Button>
            <Button disabled={!upiUrl || sell.isPending} onClick={() => sell.mutate('UPI')}>{sell.isPending ? 'Saving…' : 'Payment received'}</Button></DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}
