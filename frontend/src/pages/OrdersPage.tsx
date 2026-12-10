import { useMemo, type ReactNode } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useMyOrders } from '@/hooks/orderHooks';
import { useStages } from '@/hooks/siteHooks';
import type { OrderDto, PaymentState } from '@/types/order';
import { Card, CardContent } from '@/components/ui/card';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { inr } from '@/lib/format';

const PAYMENT_LABEL: Record<PaymentState, string> = {
  AWAITING_PAYMENT: 'Awaiting payment',
  PAID: 'Paid',
  FAILED: 'Failed',
  REFUND_PENDING: 'Refund pending',
  REFUNDED: 'Refunded',
};
const BOOK_WORKFLOW = 'book_order';
const REQUEST_WORKFLOW = 'reader_request';
// Used only until the workflow's stages load (then the stage's own `terminal` flag decides).
const FALLBACK_FINISHED = ['COMPLETED', 'CLOSED', 'CANCELLED', 'DELIVERED', 'COLLECTED'];

const humanize = (code?: string | null) =>
  code ? code.toLowerCase().replace(/_/g, ' ').replace(/^\w/, (c) => c.toUpperCase()) : '—';

function OrderList({ orders, labels, empty, isRequest }: {
  orders: OrderDto[]; labels: Record<string, string>; empty: ReactNode; isRequest: boolean;
}) {
  if (orders.length === 0) return <div className="paper-card p-5 text-sm text-muted-foreground">{empty}</div>;
  return (
    <ul className="space-y-3">
      {orders.map((o) => (
        <li key={o.id}>
          <Link to={`/orders/${o.id}`} className="block">
            <Card className="transition-colors hover:bg-muted/50">
              <CardContent className="flex flex-wrap items-center justify-between gap-3 p-4">
                <div className="min-w-0 space-y-1">
                  <p className="font-medium">{o.orderNumber}</p>
                  <p className="break-words text-sm text-muted-foreground">
                    {o.items.map((i) => i.name).join(', ')}
                  </p>
                  <p className="text-xs text-muted-foreground">
                    {new Date(o.createdAt).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })}
                    {!isRequest && ` · ${o.items.reduce((n, i) => n + i.quantity, 0)} item(s) · ${o.fulfillmentType === 'DELIVERY' ? 'Delivery' : 'Pickup at the stall'}`}
                  </p>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <Badge variant="outline">{labels[o.currentStageCode ?? ''] ?? humanize(o.currentStageCode)}</Badge>
                  {!isRequest && <Badge variant="secondary">{PAYMENT_LABEL[o.paymentState]}</Badge>}
                  {o.total > 0 && <span className="font-semibold">{inr(o.total)}</span>}
                </div>
              </CardContent>
            </Card>
          </Link>
        </li>
      ))}
    </ul>
  );
}

/** Customer orders and Ask Anand requests (RequireAuth). Public page → shadcn cards, never ag-grid. */
export default function OrdersPage() {
  const { data: orders, isLoading } = useMyOrders();
  const [sp, setSp] = useSearchParams();
  const { data: bookStages } = useStages(BOOK_WORKFLOW);
  const { data: requestStages } = useStages(REQUEST_WORKFLOW);
  const { bookLabels, requestLabels, terminal } = useMemo(() => {
    const bl: Record<string, string> = {};
    const rl: Record<string, string> = {};
    const t = new Set<string>();
    (bookStages ?? []).forEach((s) => { bl[s.code] = s.label; if (s.terminal) t.add(s.code); });
    (requestStages ?? []).forEach((s) => { rl[s.code] = s.label; });
    return { bookLabels: bl, requestLabels: rl, terminal: t };
  }, [bookStages, requestStages]);

  const all = orders ?? [];
  const books = all.filter((o) => o.workflowCode !== REQUEST_WORKFLOW);
  const requests = all.filter((o) => o.workflowCode === REQUEST_WORKFLOW);
  const finished = (o: OrderDto) => {
    const code = o.currentStageCode ?? '';
    return terminal.size > 0 && o.workflowCode === BOOK_WORKFLOW ? terminal.has(code) : FALLBACK_FINISHED.includes(code);
  };
  const activeBooks = books.filter((o) => !finished(o));
  const pastBooks = books.filter(finished);
  const tab = sp.get('tab') === 'requests' ? 'requests' : 'books';
  const setTab = (t: string) => {
    const next = new URLSearchParams(sp);
    if (t === 'requests') next.set('tab', 'requests'); else next.delete('tab');
    setSp(next, { replace: true });
  };

  return (
    <div className="page page--narrow space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="font-display h-section text-primary">My orders</h1>
          <p className="text-muted-foreground">Track your book orders and your requests to Anand.</p>
        </div>
        <Button asChild variant="outline"><Link to="/books">Browse books</Link></Button>
      </div>

      {isLoading ? (
        <p className="text-sm text-muted-foreground">Loading…</p>
      ) : (
        <Tabs value={tab} onValueChange={setTab}>
          <TabsList className="grid w-full grid-cols-2 sm:inline-flex sm:w-auto">
            <TabsTrigger value="books">Book orders ({books.length})</TabsTrigger>
            <TabsTrigger value="requests">Ask Anand ({requests.length})</TabsTrigger>
          </TabsList>

          <TabsContent value="books" className="mt-4 space-y-6">
            <section aria-labelledby="active-orders" className="space-y-3">
              <h2 id="active-orders" className="text-lg font-semibold">In progress</h2>
              <OrderList orders={activeBooks} labels={bookLabels} isRequest={false}
                empty={<>Nothing on its way right now. <Link className="underline" to="/books">Find your next book</Link>.</>} />
            </section>
            <section aria-labelledby="past-orders" className="space-y-3">
              <h2 id="past-orders" className="text-lg font-semibold">Past orders</h2>
              <OrderList orders={pastBooks} labels={bookLabels} isRequest={false} empty="No past orders yet." />
            </section>
          </TabsContent>

          <TabsContent value="requests" className="mt-4 space-y-3">
            <p className="text-sm text-muted-foreground">
              Open a request to read Anand’s reply and continue the conversation.{' '}
              <Link className="underline" to="/ask-anand?tab=mine">See all conversations</Link> or{' '}
              <Link className="underline" to="/ask-anand">ask Anand something new</Link>.
            </p>
            <OrderList orders={requests} labels={requestLabels} isRequest
              empty={<>You haven’t asked Anand anything yet. <Link className="underline" to="/ask-anand">Ask Anand</Link>.</>} />
          </TabsContent>
        </Tabs>
      )}
    </div>
  );
}
