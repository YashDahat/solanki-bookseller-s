// Stock and UPI fields added to existing types (module augmentation) plus counter-sale types.
import type { SiteBook } from '@/types/site';

declare module '@/types/site' {
  interface SiteBook {
    stockTracked?: boolean;
    stockOnHand?: number | null;
    lowStockThreshold?: number | null;
    availability?: 'IN_STOCK' | 'LOW' | 'OUT' | 'UNTRACKED';
    stockLeft?: number | null;
    /** Admin only: seeded from a distributor bill, shelf count not verified yet (Zero-Stock Master). */
    pendingAudit?: boolean | null;
    /** Admin only: when the live shelf count was last confirmed. */
    shelfVerifiedAt?: string | null;
  }
  interface ShopSettings {
    upiId?: string | null;
    upiPayeeName?: string | null;
  }
}

export type PayMethod = 'CASH' | 'UPI' | 'RAZORPAY';

export const PAY_LABEL: Record<PayMethod, string> = { CASH: 'cash', UPI: 'UPI', RAZORPAY: 'Razorpay' };

export interface CounterSale {
  id: number; saleNumber: string; createdAt: string; paymentMethod: PayMethod; status: 'COMPLETED' | 'VOIDED';
  totalRupees: number; subtotalRupees?: number | null; discountPercent?: number | null; discountRupees?: number | null;
  customerPhone?: string | null; gatewayPaymentId?: string | null; voidReason?: string | null;
  items: { bookId: number; title: string; quantity: number; unitPriceRupees: number }[];
  receiptWhatsappUrl?: string | null;
}

export interface CounterSaleInput {
  items: { bookId: number; quantity: number }[];
  paymentMethod: PayMethod;
  customerPhone?: string;
  discountPercent?: number;
  gatewayOrderId?: string;
  gatewayPaymentId?: string;
  gatewaySignature?: string;
}

/** Razorpay order opened server-side for the counter cart (amount in paise, priced from the DB). */
export interface CounterRazorpayOrder {
  gatewayOrderId: string; keyId: string; amount: number; currency: string;
  totalRupees: number; subtotalRupees: number; discountRupees: number; demo: boolean;
}

export interface SalesSummary {
  date: string; salesCount: number; booksSold: number; totalRupees: number; cashRupees: number; upiRupees: number; voidedCount: number;
  razorpayRupees?: number;
  discountRupees?: number;
  topBooks: { title: string; quantity: number }[]; lowStock: SiteBook[];
}

export type ReceiveResult = { found: true; book: SiteBook } | { found: false; isbn: string };

/** Shelf verification: pick by bookId or a scanned isbn, then add copies (+N) or set the exact live count. */
export interface ShelfVerifyInput { bookId?: number; isbn?: string; addCopies?: number; setCount?: number }

export type ShelfVerifyResult =
  | { found: true; book: SiteBook; before: number; after: number; wasPending: boolean }
  | { found: false; isbn: string };
