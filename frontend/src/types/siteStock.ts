// Stock and UPI fields added to existing types (module augmentation) plus counter-sale types.
import type { SiteBook } from '@/types/site';

declare module '@/types/site' {
  interface SiteBook {
    stockTracked?: boolean;
    stockOnHand?: number | null;
    lowStockThreshold?: number | null;
    availability?: 'IN_STOCK' | 'LOW' | 'OUT' | 'UNTRACKED';
    stockLeft?: number | null;
  }
  interface ShopSettings {
    upiId?: string | null;
    upiPayeeName?: string | null;
  }
}

export type PayMethod = 'CASH' | 'UPI';

export interface CounterSale {
  id: number; saleNumber: string; createdAt: string; paymentMethod: PayMethod; status: 'COMPLETED' | 'VOIDED';
  totalRupees: number; subtotalRupees?: number | null; discountPercent?: number | null; discountRupees?: number | null;
  customerPhone?: string | null; voidReason?: string | null;
  items: { bookId: number; title: string; quantity: number; unitPriceRupees: number }[];
  receiptWhatsappUrl?: string | null;
}

export interface SalesSummary {
  date: string; salesCount: number; booksSold: number; totalRupees: number; cashRupees: number; upiRupees: number; voidedCount: number;
  discountRupees?: number;
  topBooks: { title: string; quantity: number }[]; lowStock: SiteBook[];
}

export type ReceiveResult = { found: true; book: SiteBook } | { found: false; isbn: string };
