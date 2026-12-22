import { useSearchParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { AlertTriangle, ClipboardCheck, FileText, PackageX, ScanLine, Truck } from 'lucide-react';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import StockMatrix from '@/pages/admin/desk/StockMatrix';
import InvoiceIntake from '@/pages/admin/desk/InvoiceIntake';
import ShelfAudit from '@/pages/admin/desk/ShelfAudit';
import CounterSale from '@/pages/admin/desk/CounterSale';
import RestockHub from '@/pages/admin/desk/RestockHub';
import Suppliers from '@/pages/admin/desk/Suppliers';
import EndOfDay from '@/pages/admin/desk/EndOfDay';
import { productsDeskService } from '@/services/productsDeskService';

const TABS = [
  { id: 'stock', label: 'Stock matrix' },
  { id: 'intake', label: 'Bill intake' },
  { id: 'audit', label: 'Verify shelf' },
  { id: 'sale', label: 'Counter checkout' },
  { id: 'restock', label: 'Restock' },
  { id: 'suppliers', label: 'Suppliers' },
  { id: 'day', label: 'End of day' },
] as const;
type TabId = (typeof TABS)[number]['id'];

/** The one screen for books at the stall: stock, bill intake, shelf audit, counter checkout, restock and the day's close. */
export default function AdminDeskPage() {
  const [params, setParams] = useSearchParams();
  const raw = params.get('tab');
  const tab: TabId = TABS.some((t) => t.id === raw) ? (raw as TabId) : 'stock';
  const go = (t: string) => setParams((p) => { const n = new URLSearchParams(p); n.set('tab', t); return n; }, { replace: true });
  const { data: s } = useQuery({ queryKey: ['desk-status'], queryFn: productsDeskService.status, refetchInterval: 60_000 });

  const pill = (to: TabId, Icon: typeof FileText, label: string, n: number | undefined, warn: boolean) => (
    <button type="button" onClick={() => go(to)}
      className={`flex min-h-[44px] items-center gap-2 rounded-md border px-3 py-2 text-left text-sm ${warn ? 'border-amber-500/60 bg-amber-500/10' : 'bg-card'} hover:bg-accent`}>
      <Icon size={18} aria-hidden="true" /><span><span className="font-semibold">{n ?? '–'}</span> {label}</span>
    </button>
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h1 className="text-2xl font-bold">Products desk</h1>
        {s && <p className="text-sm text-muted-foreground">{s.activeBooks} books · {s.trackedBooks} counted</p>}
      </div>
      <div className="flex flex-wrap gap-2" aria-label="Live status">
        {pill('intake', FileText, 'bills to verify', s?.pendingInvoices, (s?.pendingInvoices ?? 0) > 0)}
        {pill('audit', ScanLine, 'titles pending shelf audit', s?.pendingAudit, (s?.pendingAudit ?? 0) > 0)}
        {pill('stock', AlertTriangle, 'running low', s?.lowStock, (s?.lowStock ?? 0) > 0)}
        {pill('stock', PackageX, 'out of stock', s?.outOfStock, (s?.outOfStock ?? 0) > 0)}
        {pill('restock', ClipboardCheck, 'orders to review', s?.restockDrafts, (s?.restockDrafts ?? 0) > 0)}
        {pill('restock', Truck, 'approved, not sent', s?.restockApproved, (s?.restockApproved ?? 0) > 0)}
      </div>
      <Tabs value={tab} onValueChange={go}>
        <TabsList className="flex h-auto flex-wrap justify-start">
          {TABS.map((t) => <TabsTrigger key={t.id} value={t.id}>{t.label}</TabsTrigger>)}
        </TabsList>
        <TabsContent value="stock" className="pt-4"><StockMatrix /></TabsContent>
        <TabsContent value="intake" className="pt-4"><InvoiceIntake /></TabsContent>
        <TabsContent value="audit" className="pt-4"><ShelfAudit /></TabsContent>
        <TabsContent value="sale" className="pt-4"><CounterSale /></TabsContent>
        <TabsContent value="restock" className="pt-4"><RestockHub /></TabsContent>
        <TabsContent value="suppliers" className="pt-4"><Suppliers /></TabsContent>
        <TabsContent value="day" className="pt-4"><EndOfDay /></TabsContent>
      </Tabs>
    </div>
  );
}
