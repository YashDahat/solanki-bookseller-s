// Types for the Solanki site API (mirror the backend hand-off).
export type ShelfStatus = 'ON_SHELF' | 'CAN_SOURCE' | 'OUT_OF_PRINT';

export interface SiteBook {
  id: number;
  itemType: 'BOOK';
  slug: string;
  title: string;
  author: string;
  isbn13?: string | null;
  genre: string;
  genreLabel: string;
  format: string;
  priceRupees: number;
  mrpRupees: number;
  shelfStatus: ShelfStatus;
  shelfUpdatedAt?: string | null;
  shelfLocation?: string | null;
  staffNote?: string | null;
  coverImageUrl?: string | null;
  featured: boolean;
  active: boolean;
  demo: boolean;
  orderable: boolean;
  workflowCode: string;
  related?: SiteBook[];
}

export interface BookPage { content: SiteBook[]; page: number; size: number; totalElements: number; totalPages: number }
export interface GenreCount { code: string; label: string; count: number }

export interface ShopInfo {
  name: string; address: string; phone: string; phoneHref: string; whatsapp: string; whatsappUrl: string; mapsUrl: string;
  hours: { day: string; open: string | null; close: string | null; closed: boolean }[];
  isOpenNow: boolean; closesAt?: string | null;
  nextOpening?: { day: string; date: string; time: string } | null;
  rating: number; reviewCount: number; payments: string[];
  deliveryEnabled: boolean; deliveryFeeRupees: number; deliveryPinPrefix: string; replyByHour: number;
}

export interface ShopSettings { id: number; deliveryEnabled: boolean; deliveryFeeRupees: number; deliveryPinPrefix: string; whatsappNumber: string; replyByHour: number; updatedAt?: string }

export interface WayToEarn { eventType: string; label: string; coins: number; perDayCap?: number | null; onceOnly?: boolean }

export interface StageInfo {
  code: string; label: string; ordinal: number; initial: boolean; onPaidEntry: boolean; terminal: boolean;
  cancellable: boolean; refundPolicy: string; refundPercent: number; targetMinutes?: number | null;
}

export interface PickupOptions {
  dates: { date: string; day: string; today: boolean; open: string; close: string }[];
  windows: { code: string; label: string; todayOnly: boolean }[];
  deliveryEnabled: boolean; deliveryFeeRupees: number; deliveryPinPrefix: string;
}

export interface BookOrderRequest {
  items: { itemType: 'BOOK'; itemId: number; quantity: number }[];
  fulfilment: 'PICKUP' | 'DELIVERY';
  pickupDate?: string | null; pickupWindow?: string | null; addressId?: number | null;
  whatsappPhone?: string | null; giftNote?: string | null;
  connectorSelections?: Record<string, string>;
}

export interface BookOrderDetails {
  orderId: number; fulfilment: 'PICKUP' | 'DELIVERY'; pickupDate?: string | null; pickupWindow?: string | null;
  pickupWindowLabel?: string | null; addressId?: number | null; deliveryPincode?: string | null;
  whatsappPhone?: string | null; giftNote?: string | null;
}

export type RequestType = 'RECOMMEND' | 'SOURCE' | 'NOTIFY';

export interface ReaderRequestInput {
  requestType: RequestType;
  lastLoved?: string; favouriteAuthors?: string; genres?: string;
  readingFor?: 'SELF' | 'GIFT' | 'CHILD'; childAge?: number | null;
  budget?: string; language?: string;
  title?: string; author?: string; isbn?: string; edition?: string; copies?: number;
  contactPhone: string; preferWhatsapp: boolean; notes?: string;
}

export type RequestMessageAuthor = 'READER' | 'ANAND';

/** One message in an Ask Anand conversation (id is null for a reply made before conversations existed). */
export interface RequestMessage { id?: number | null; author: RequestMessageAuthor; body: string; createdAt: string }

export interface ReaderRequest extends ReaderRequestInput {
  id: number; orderId: number; orderNumber?: string; stageCode: string; stageLabel: string; cancellable: boolean;
  budgetLabel?: string | null; replyText?: string | null; repliedAt?: string | null; createdAt: string;
  /** null in the reader's list view; present on the detail and admin views. */
  picks: { position: number; note?: string | null; book: SiteBook }[] | null;
  customerName?: string | null;
  messages: RequestMessage[];
  /** The reader spoke last (or nobody has replied yet) and the request is still open. */
  awaitingAnand: boolean;
  /** Still open for new messages (not closed or withdrawn). */
  open: boolean;
  lastActivityAt?: string | null;
}

export interface NextStep {
  kind: 'BOOK_ORDER' | 'READER_REQUEST' | 'REORDER' | 'NONE';
  orderId?: number | null; orderNumber?: string | null; workflowCode?: string | null; stageCode?: string | null; stageLabel?: string | null;
}

export interface SiteSuggestion {
  id: number; userId?: number; text: string; area: string; status: 'NEW' | 'PLANNED' | 'DONE'; publicNote?: string | null; createdAt: string; updatedAt?: string;
}
