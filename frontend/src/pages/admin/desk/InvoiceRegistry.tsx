import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Eye } from 'lucide-react';
import type { ColDef } from 'ag-grid-community';
import { AdminDataGrid } from '@/components/admin/AdminDataGrid';
import { type RowAction } from '@/components/admin/RowActionsCell';
import { BulkUploadDialog } from '@/components/admin/BulkUploadDialog';
import { inr } from '@/lib/format';
import { REGISTRY_STATUS_LABEL } from '@/config/productsDesk';
import { productsDeskService } from '@/services/productsDeskService';
import type { InvoiceRegistryEntry } from '@/types/productsDesk';

const when = (iso?: string | null) => (iso ? new Date(iso).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Kolkata' }) : '');

/**
 * Unique invoice ID registry: every distributor bill number seen at intake, by supplier. A bill already "In stock"
 * can never be added again; a repeat scan shows as "Duplicate blocked". Past paper bills can be imported so a later
 * scan of them is caught too.
 */
export default function InvoiceRegistry({ onViewBill }: { onViewBill: (purchaseInvoiceId: number) => void }) {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['invoice-registry'], queryFn: productsDeskService.invoiceRegistry });
  const cols: ColDef<InvoiceRegistryEntry>[] = [
    { field: 'invoiceId', headerName: 'Invoice no.', width: 140 },
    { field: 'supplierName', headerName: 'Supplier', flex: 1, minWidth: 180, valueFormatter: (p) => p.value || 'Not recorded' },
    { field: 'invoiceDate', headerName: 'Bill date', width: 120 },
    { field: 'lineCount', headerName: 'Lines', width: 90 },
    { field: 'totalAmount', headerName: 'Net total', width: 120, valueFormatter: (p) => (p.value == null ? '' : inr(Math.round(Number(p.value)))) },
    { field: 'scannedAt', headerName: 'Scanned', width: 170, valueFormatter: (p) => when(p.value as string) },
    { field: 'processedAt', headerName: 'Added to stock', width: 170, valueFormatter: (p) => when(p.value as string) },
    { field: 'status', headerName: 'Status', width: 160, valueFormatter: (p) => (p.value ? REGISTRY_STATUS_LABEL[p.value as keyof typeof REGISTRY_STATUS_LABEL] : '') },
    { field: 'entrySource', headerName: 'From', width: 110, valueFormatter: (p) => (p.value === 'IMPORT' ? 'Imported' : 'Desk') },
  ];
  const actions: RowAction<InvoiceRegistryEntry>[] = [
    { label: 'View intake record', icon: Eye, onClick: (r) => r.purchaseInvoiceId != null && onViewBill(r.purchaseInvoiceId), hidden: (r) => r.purchaseInvoiceId == null },
  ];
  return (
    <section className="space-y-3" aria-labelledby="ii-registry">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="ii-registry" className="text-lg font-semibold">Invoice registry</h2>
        <BulkUploadDialog title="Import past bills" columns={['invoice_id', 'supplier_name', 'invoice_date', 'total_amount', 'line_count']}
          sampleRow={['IBD/2026/10452', 'India Book Distributors', '2026-12-01', '18450.00', '24']} templateName="invoice-registry-template.csv"
          onUpload={(file) => productsDeskService.bulkInvoiceRegistry(file).then((r) => { qc.invalidateQueries({ queryKey: ['invoice-registry'] }); return r; })} />
      </div>
      <p className="text-sm text-muted-foreground">Every bill number is matched with its supplier, ignoring spaces, slashes and dashes. A bill already added to stock is never added twice. Import bills you took in on paper so a repeat scan of them is caught too.</p>
      <AdminDataGrid<InvoiceRegistryEntry> rowData={data ?? []} columnDefs={cols} actions={actions} emptyMessage="No bill numbers registered yet." height="360px" />
    </section>
  );
}
