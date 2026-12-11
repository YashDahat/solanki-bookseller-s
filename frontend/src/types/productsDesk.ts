// Products desk: suppliers, distributor bill intake, restock purchase orders, live status.

export interface Supplier {
  id: number;
  supplierName: string;
  marketArea?: string | null;
  contactName?: string | null;
  whatsappNumber?: string | null;
  contactEmail?: string | null;
  supplierNotes?: string | null;
  active: boolean;
  demo: boolean;
  bookCount: number;
  createdAt?: string;
  updatedAt?: string;
}

export interface SupplierInput {
  supplierName: string;
  marketArea?: string | null;
  contactName?: string | null;
  whatsappNumber?: string | null;
  contactEmail?: string | null;
  supplierNotes?: string | null;
  active?: boolean;
  demo?: boolean;
}

export interface SupplierAssignment { bookId: number; supplierId: number }

export type InvoiceStatus = 'DRAFT' | 'COMMITTED' | 'DISCARDED';
export type InvoiceSource = 'PHOTO' | 'PDF' | 'SPREADSHEET' | 'TEXT' | 'SCAN';

export interface InvoiceLineInput {
  isbn?: string | null;
  hsnCode?: string | null;
  title?: string | null;
  author?: string | null;
  publisher?: string | null;
  quantity: number;
  mrpRupees?: number | null;
  discountPercent?: number | null;
  netValue?: number | null;
  genre?: string | null;
  coverImageUrl?: string | null;
}

export interface InvoiceInput {
  supplierId?: number | null;
  billNumber?: string | null;
  billDate?: string | null;
  sourceType: InvoiceSource;
  notes?: string | null;
  lines: InvoiceLineInput[];
}

export interface InvoiceLine {
  id: number;
  lineNo: number;
  isbn13?: string | null;
  hsnCode?: string | null;
  title?: string | null;
  author?: string | null;
  publisher?: string | null;
  quantity: number;
  mrpRupees?: number | null;
  discountPercent?: number | null;
  netValue?: number | null;
  genre?: string | null;
  coverImageUrl?: string | null;
  matchedBookId?: number | null;
  matchedTitle?: string | null;
  matchedStock?: number | null;
  bookId?: number | null;
  commitResult?: 'ADDED' | 'CREATED' | null;
}

export interface PurchaseInvoice {
  id: number;
  supplierId?: number | null;
  supplierName?: string | null;
  billNumber?: string | null;
  billDate?: string | null;
  distributorName?: string | null;
  sourceType?: InvoiceSource | null;
  aiExtracted?: boolean;
  status: InvoiceStatus;
  notes?: string | null;
  lineCount: number;
  totalCopies: number;
  newBooks: number;
  netValueTotal?: number | null;
  createdAt: string;
  committedAt?: string | null;
  lines?: InvoiceLine[] | null;
}

/** Whether Gemini bill reading is switched on (GEMINI_API_KEY set on the server). */
export interface InvoiceAiStatus { configured: boolean; model: string }

export type RestockStatus = 'DRAFT' | 'APPROVED' | 'SENT' | 'CANCELLED';

export interface RestockLine {
  id: number;
  bookId: number;
  title: string;
  author?: string | null;
  isbn13?: string | null;
  onHand: number;
  soldLast7: number;
  suggestedQty: number;
  orderQty: number;
}

export interface RestockOrder {
  id: number;
  supplierId?: number | null;
  supplierName?: string | null;
  supplierArea?: string | null;
  supplierHasWhatsapp: boolean;
  status: RestockStatus;
  batchDate: string;
  generatedBy: 'NIGHTLY' | 'MANUAL';
  generatedAt: string;
  approvedAt?: string | null;
  sentAt?: string | null;
  lineCount: number;
  totalCopies: number;
  lines: RestockLine[];
  supplierWhatsappUrl?: string | null;
}

export interface DeskStatus {
  activeBooks: number;
  trackedBooks: number;
  lowStock: number;
  outOfStock: number;
  pendingInvoices: number;
  restockDrafts: number;
  restockApproved: number;
  nextRestockRun: string;
  reviewWhatsappUrl?: string | null;
}
