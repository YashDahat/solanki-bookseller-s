import apiClient from '@/api/client';
import type { SiteBook } from '@/types/site';
import type {
  CounterRazorpayOrder, CounterSale, CounterSaleInput, ReceiveResult, SalesSummary, ShelfVerifyInput, ShelfVerifyResult,
} from '@/types/siteStock';

export const stockService = {
  lookup: async (q: string) => (await apiClient.get<SiteBook[]>('/api/v1/admin/books/lookup', { params: { q } })).data,
  receive: async (isbn: string, copies: number) => (await apiClient.post<ReceiveResult>('/api/v1/admin/books/stock/receive', { isbn, copies })).data,
  /** Zero-Stock Master shelf sweep: confirm the live count for a scanned or tapped book. */
  verifyShelf: async (body: ShelfVerifyInput) => (await apiClient.post<ShelfVerifyResult>('/api/v1/admin/books/shelf-verify', body)).data,
  lowStock: async () => (await apiClient.get<SiteBook[]>('/api/v1/admin/books/low-stock')).data,
  createSale: async (body: CounterSaleInput) => (await apiClient.post<CounterSale>('/api/v1/admin/counter-sales', body)).data,
  /** Opens a Razorpay order for the cart; the server prices it, the sale is recorded only after verification. */
  razorpayOrder: async (body: Pick<CounterSaleInput, 'items' | 'discountPercent'>) =>
    (await apiClient.post<CounterRazorpayOrder>('/api/v1/admin/counter-sales/razorpay-order', body)).data,
  voidSale: async (id: number, reason: string) => (await apiClient.post<CounterSale>(`/api/v1/admin/counter-sales/${id}/void`, { reason })).data,
  sales: async (date?: string) => (await apiClient.get<CounterSale[]>('/api/v1/admin/counter-sales', { params: { date } })).data,
  summary: async (date?: string) => (await apiClient.get<SalesSummary>('/api/v1/admin/counter-sales/summary', { params: { date } })).data,
};
