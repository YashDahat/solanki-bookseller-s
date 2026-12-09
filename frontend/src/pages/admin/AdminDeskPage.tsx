import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import CounterSale from '@/pages/admin/desk/CounterSale';
import ReceiveStock from '@/pages/admin/desk/ReceiveStock';
import Inventory from '@/pages/admin/desk/Inventory';
import EndOfDay from '@/pages/admin/desk/EndOfDay';

/** One screen for the stall: sell at the counter, receive deliveries, check stock, close the day. */
export default function AdminDeskPage() {
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-bold">Shop desk</h1>
      <Tabs defaultValue="sale">
        <TabsList className="flex h-auto flex-wrap">
          <TabsTrigger value="sale">Counter sale</TabsTrigger>
          <TabsTrigger value="receive">Receive stock</TabsTrigger>
          <TabsTrigger value="stock">Inventory</TabsTrigger>
          <TabsTrigger value="day">End of day</TabsTrigger>
        </TabsList>
        <TabsContent value="sale" className="pt-4"><CounterSale /></TabsContent>
        <TabsContent value="receive" className="pt-4"><ReceiveStock /></TabsContent>
        <TabsContent value="stock" className="pt-4"><Inventory /></TabsContent>
        <TabsContent value="day" className="pt-4"><EndOfDay /></TabsContent>
      </Tabs>
    </div>
  );
}
