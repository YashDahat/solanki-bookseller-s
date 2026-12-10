// Solanki site SDK — typed wrappers over the backend hand-off endpoints.
import apiClient from '@/api/client';
import type { BulkUploadResult } from '@/types/bulkUpload';
import type { OrderDto, QuoteResponse } from '@/types/order';
import type {
  BookOrderDetails, BookOrderRequest, BookPage, GenreCount, NextStep, PickupOptions, ReaderRequest,
  ReaderRequestInput, ShelfStatus, ShopInfo, ShopSettings, SiteBook, SiteSuggestion, StageInfo, WayToEarn,
} from '@/types/site';

const upload = async (url: string, file: File): Promise<BulkUploadResult> => {
  const form = new FormData();
  form.append('file', file);
  const { data } = await apiClient.post<BulkUploadResult>(url, form, { headers: { 'Content-Type': 'multipart/form-data' } });
  return data;
};

export interface BookFilter { q?: string; genre?: string; status?: string; featured?: boolean; page?: number; size?: number }
export interface UpsertBook {
  slug?: string | null; title: string; author: string; isbn13?: string | null; genre: string; format: string;
  priceRupees: number; mrpRupees?: number | null; shelfStatus: ShelfStatus; shelfLocation?: string | null;
  staffNote?: string | null; coverImageUrl?: string | null; featured?: boolean; active?: boolean; demo?: boolean;
}

export const siteService = {
  shopInfo: async () => (await apiClient.get<ShopInfo>('/api/v1/public/shop-info')).data,
  waysToEarn: async () => (await apiClient.get<WayToEarn[]>('/api/v1/public/loyalty/ways-to-earn')).data,
  stages: async (code: string) => (await apiClient.get<StageInfo[]>(`/api/v1/public/workflows/${code}/stages`)).data,

  books: async (f: BookFilter = {}) => (await apiClient.get<BookPage>('/api/v1/public/books', {
    params: { q: f.q || undefined, genre: f.genre || undefined, status: f.status || undefined, featured: f.featured || undefined, page: f.page ?? 0, size: f.size ?? 24 },
  })).data,
  genres: async () => (await apiClient.get<GenreCount[]>('/api/v1/public/books/genres')).data,
  book: async (slug: string) => (await apiClient.get<SiteBook>(`/api/v1/public/books/${slug}`)).data,

  pickupOptions: async () => (await apiClient.get<PickupOptions>('/api/v1/public/book-orders/pickup-options')).data,
  validateBookOrder: async (req: Partial<BookOrderRequest>) =>
    (await apiClient.post<{ valid: boolean; errors: Record<string, string> }>('/api/v1/book-orders/validate', req)).data,
  quoteBookOrder: async (req: { items: BookOrderRequest['items']; fulfilment: 'PICKUP' | 'DELIVERY'; addressId?: number | null }) =>
    (await apiClient.post<QuoteResponse>('/api/v1/book-orders/quote', req)).data,
  placeBookOrder: async (req: BookOrderRequest) =>
    (await apiClient.post<{ order: OrderDto; details: BookOrderDetails }>('/api/v1/book-orders', req)).data,
  bookOrderDetails: async (orderId: number) => (await apiClient.get<BookOrderDetails>(`/api/v1/book-orders/${orderId}/details`)).data,

  placeRequest: async (req: ReaderRequestInput) =>
    (await apiClient.post<{ order: OrderDto; request: ReaderRequest }>('/api/v1/reader-requests', req)).data,
  requestByOrder: async (orderId: number) => (await apiClient.get<ReaderRequest>(`/api/v1/reader-requests/by-order/${orderId}`)).data,
  myRequests: async () => (await apiClient.get<ReaderRequest[]>('/api/v1/reader-requests/mine')).data,
  postRequestMessage: async (requestId: number, body: string) =>
    (await apiClient.post<ReaderRequest>(`/api/v1/reader-requests/${requestId}/messages`, { body })).data,

  suggest: async (req: { text: string; area: string }) => (await apiClient.post<SiteSuggestion>('/api/v1/suggestions', req)).data,
  mySuggestions: async () => (await apiClient.get<SiteSuggestion[]>('/api/v1/suggestions/mine')).data,
  actedOn: async () => (await apiClient.get<{ id: number; text: string; area: string; publicNote: string; updatedAt: string }[]>('/api/v1/public/suggestions/acted-on')).data,

  favourites: async () => (await apiClient.get<SiteBook[]>('/api/v1/favourites')).data,
  favouriteIds: async () => (await apiClient.get<number[]>('/api/v1/favourites/ids')).data,
  addFavourite: async (id: number) => { await apiClient.post(`/api/v1/favourites/${id}`); },
  removeFavourite: async (id: number) => { await apiClient.delete(`/api/v1/favourites/${id}`); },
  nextStep: async () => (await apiClient.get<NextStep>('/api/v1/me/next-step')).data,

  // ── Admin ──
  adminBooks: async () => (await apiClient.get<SiteBook[]>('/api/v1/admin/books')).data,
  createBook: async (b: UpsertBook) => (await apiClient.post<SiteBook>('/api/v1/admin/books', b)).data,
  updateBook: async (id: number, b: UpsertBook) => (await apiClient.put<SiteBook>(`/api/v1/admin/books/${id}`, b)).data,
  deleteBook: async (id: number) => { await apiClient.delete(`/api/v1/admin/books/${id}`); },
  setShelfStatus: async (id: number, shelfStatus: ShelfStatus) => (await apiClient.patch<SiteBook>(`/api/v1/admin/books/${id}/shelf-status`, { shelfStatus })).data,
  bulkBooks: (file: File) => upload('/api/v1/admin/books/bulk-upload', file),

  adminRequests: async () => (await apiClient.get<ReaderRequest[]>('/api/v1/admin/reader-requests')).data,
  replyRequest: async (id: number, body: { replyText: string; picks: { bookId: number; note?: string | null }[] }) =>
    (await apiClient.put<ReaderRequest>(`/api/v1/admin/reader-requests/${id}/reply`, body)).data,
  bulkRequests: (file: File) => upload('/api/v1/admin/reader-requests/bulk-upload', file),

  adminSuggestions: async () => (await apiClient.get<SiteSuggestion[]>('/api/v1/admin/suggestions')).data,
  updateSuggestion: async (id: number, body: { text: string; area: string; status?: string; publicNote?: string | null }) =>
    (await apiClient.put<SiteSuggestion>(`/api/v1/admin/suggestions/${id}`, body)).data,
  setSuggestionStatus: async (id: number, status: string, publicNote?: string | null) =>
    (await apiClient.patch<SiteSuggestion>(`/api/v1/admin/suggestions/${id}/status`, { status, publicNote })).data,
  deleteSuggestion: async (id: number) => { await apiClient.delete(`/api/v1/admin/suggestions/${id}`); },
  bulkSuggestions: (file: File) => upload('/api/v1/admin/suggestions/bulk-upload', file),

  shopSettings: async () => (await apiClient.get<ShopSettings>('/api/v1/admin/shop-settings')).data,
  saveShopSettings: async (s: Partial<ShopSettings>) => (await apiClient.put<ShopSettings>('/api/v1/admin/shop-settings', s)).data,
};
