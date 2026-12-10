import apiClient from '@/api/client';
import type { SiteBook } from '@/types/site';
import type { CounterSale, PayMethod, ReceiveResult, SalesSummary } from '@/types/siteStock';

export const stockService = {
  lookup: async (q: string) => (await apiClient.get<SiteBook[]>('/api/v1/admin/books/lookup', { params: { q } })).data,
  receive: async (isbn: string, copies: number) => (await apiClient.post<ReceiveResult>('/api/v1/admin/books/stock/receive', { isbn, copies })).data,
  lowStock: async () => (await apiClient.get<SiteBook[]>('/api/v1/admin/books/low-stock')).data,
  createSale: async (body: { items: { bookId: number; quantity: number }[]; paymentMethod: PayMethod; customerPhone?: string; discountPercent?: number }) =>
    (await apiClient.post<CounterSale>('/api/v1/admin/counter-sales', body)).data,
  voidSale: async (id: number, reason: string) => (await apiClient.post<CounterSale>(`/api/v1/admin/counter-sales/${id}/void`, { reason })).data,
  sales: async (date?: string) => (await apiClient.get<CounterSale[]>('/api/v1/admin/counter-sales', { params: { date } })).data,
  summary: async (date?: string) => (await apiClient.get<SalesSummary>('/api/v1/admin/counter-sales/summary', { params: { date } })).data,
};
