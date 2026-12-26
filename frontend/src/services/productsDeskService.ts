import apiClient from '@/api/client';
import type { BulkUploadResult } from '@/types/bulkUpload';
import type {
  BookSource, BookSourceInput, DeskStatus, InvoiceAiStatus, InvoiceDuplicateCheck, InvoiceInput, InvoiceRegistryEntry,
  PurchaseInvoice, RestockOrder, Supplier,
  SupplierAssignment, SupplierInput,
} from '@/types/productsDesk';

const upload = async (url: string, file: File): Promise<BulkUploadResult> => {
  const form = new FormData();
  form.append('file', file);
  const { data } = await apiClient.post<BulkUploadResult>(url, form, { headers: { 'Content-Type': 'multipart/form-data' } });
  return data;
};

export const productsDeskService = {
  status: async () => (await apiClient.get<DeskStatus>('/api/v1/admin/products-desk/status')).data,

  suppliers: async () => (await apiClient.get<Supplier[]>('/api/v1/admin/suppliers')).data,
  createSupplier: async (s: SupplierInput) => (await apiClient.post<Supplier>('/api/v1/admin/suppliers', s)).data,
  updateSupplier: async (id: number, s: SupplierInput) => (await apiClient.put<Supplier>(`/api/v1/admin/suppliers/${id}`, s)).data,
  deleteSupplier: async (id: number) => { await apiClient.delete(`/api/v1/admin/suppliers/${id}`); },
  bulkSuppliers: (file: File) => upload('/api/v1/admin/suppliers/bulk-upload', file),
  assignments: async () => (await apiClient.get<SupplierAssignment[]>('/api/v1/admin/suppliers/assignments')).data,
  assign: async (bookIds: number[], supplierId: number | null) =>
    (await apiClient.put<{ changed: number }>('/api/v1/admin/suppliers/assignments', { bookIds, supplierId })).data,

  /** Publisher/distributor sources per ISBN (all books, or one book). */
  bookSources: async (bookId?: number) =>
    (await apiClient.get<BookSource[]>('/api/v1/admin/book-sources', { params: bookId ? { bookId } : undefined })).data,
  createBookSource: async (b: BookSourceInput) => (await apiClient.post<BookSource>('/api/v1/admin/book-sources', b)).data,
  updateBookSource: async (id: number, b: BookSourceInput) => (await apiClient.put<BookSource>(`/api/v1/admin/book-sources/${id}`, b)).data,
  preferBookSource: async (id: number) => (await apiClient.post<BookSource>(`/api/v1/admin/book-sources/${id}/preferred`)).data,
  deleteBookSource: async (id: number) => { await apiClient.delete(`/api/v1/admin/book-sources/${id}`); },
  bulkBookSources: (file: File) => upload('/api/v1/admin/book-sources/bulk-upload', file),

  invoices: async () => (await apiClient.get<PurchaseInvoice[]>('/api/v1/admin/purchase-invoices')).data,
  invoice: async (id: number) => (await apiClient.get<PurchaseInvoice>(`/api/v1/admin/purchase-invoices/${id}`)).data,
  invoiceAiStatus: async () => (await apiClient.get<InvoiceAiStatus>('/api/v1/admin/purchase-invoices/ai-status')).data,
  /** Photo/PDF of the bill -> Gemini -> a draft bill with lines filled in (new titles enriched with covers). */
  extractInvoice: async (file: File, supplierId?: number | null) => {
    const form = new FormData();
    form.append('file', file);
    if (supplierId) form.append('supplierId', String(supplierId));
    const { data } = await apiClient.post<PurchaseInvoice>('/api/v1/admin/purchase-invoices/extract', form, {
      headers: { 'Content-Type': 'multipart/form-data' }, timeout: 180000,
    });
    return data;
  },
  createInvoice: async (b: InvoiceInput) => (await apiClient.post<PurchaseInvoice>('/api/v1/admin/purchase-invoices', b)).data,
  updateInvoice: async (id: number, b: InvoiceInput) => (await apiClient.put<PurchaseInvoice>(`/api/v1/admin/purchase-invoices/${id}`, b)).data,
  commitInvoice: async (id: number) => (await apiClient.post<PurchaseInvoice>(`/api/v1/admin/purchase-invoices/${id}/commit`)).data,
  discardInvoice: async (id: number) => (await apiClient.post<PurchaseInvoice>(`/api/v1/admin/purchase-invoices/${id}/discard`)).data,
  bulkInvoiceLines: (file: File) => upload('/api/v1/admin/purchase-invoices/bulk-upload', file),

  /** Unique invoice ID registry: every bill number seen at intake, by supplier. */
  invoiceRegistry: async () => (await apiClient.get<InvoiceRegistryEntry[]>('/api/v1/admin/invoice-registry')).data,
  /** Has this supplier's bill number already been added to stock? (invoiceId: the draft's own id, excluded) */
  checkInvoice: async (q: { billNumber: string; supplierId?: number | null; distributorName?: string | null; invoiceId?: number | null }) =>
    (await apiClient.get<InvoiceDuplicateCheck>('/api/v1/admin/invoice-registry/check', {
      params: {
        billNumber: q.billNumber,
        ...(q.supplierId ? { supplierId: q.supplierId } : {}),
        ...(q.distributorName ? { distributorName: q.distributorName } : {}),
        ...(q.invoiceId != null ? { invoiceId: q.invoiceId } : {}),
      },
    })).data,
  /** Import bills already taken in (paper) so a repeat scan of them is blocked. */
  bulkInvoiceRegistry: (file: File) => upload('/api/v1/admin/invoice-registry/bulk-upload', file),

  restockOrders: async () => (await apiClient.get<RestockOrder[]>('/api/v1/admin/restock-orders')).data,
  generateRestock: async () => (await apiClient.post<RestockOrder[]>('/api/v1/admin/restock-orders/generate')).data,
  updateRestockLines: async (id: number, lines: { lineId: number; orderQty: number }[]) =>
    (await apiClient.put<RestockOrder>(`/api/v1/admin/restock-orders/${id}/lines`, { lines })).data,
  /** Switch one draft line to another supplier's draft order (optionally making that supplier preferred). */
  moveRestockLine: async (orderId: number, lineId: number, supplierId: number, makePreferred: boolean) =>
    (await apiClient.post<RestockOrder[]>(`/api/v1/admin/restock-orders/${orderId}/lines/${lineId}/move`, { supplierId, makePreferred })).data,
  approveRestock: async (id: number) => (await apiClient.post<RestockOrder>(`/api/v1/admin/restock-orders/${id}/approve`)).data,
  markRestockSent: async (id: number) => (await apiClient.post<RestockOrder>(`/api/v1/admin/restock-orders/${id}/sent`)).data,
  cancelRestock: async (id: number) => (await apiClient.post<RestockOrder>(`/api/v1/admin/restock-orders/${id}/cancel`)).data,
  /** Downloads the purchase order .xlsx through the authenticated client. */
  downloadRestockXlsx: async (id: number, fallbackName: string) => {
    const res = await apiClient.get<Blob>(`/api/v1/admin/restock-orders/${id}/xlsx`, { responseType: 'blob' });
    const cd = String(res.headers['content-disposition'] ?? '');
    const m = /filename="?([^";]+)"?/.exec(cd);
    const url = URL.createObjectURL(res.data);
    const a = document.createElement('a');
    a.href = url;
    a.download = m?.[1] ?? fallbackName;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  },
};

