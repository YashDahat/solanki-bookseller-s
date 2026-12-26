// Products desk: suppliers, book sources (publishers/distributors per ISBN), bill intake, restock orders, live status.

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

/** One publisher + distributor a book (by ISBN) has been bought from. At most one per book is preferred. */
export interface BookSource {
  id: number;
  bookId: number;
  isbn13?: string | null;
  supplierId?: number | null;
  supplierName?: string | null;
  distributorName?: string | null;
  publisherName?: string | null;
  lastInvoiceId?: number | null;
  lastInvoiceNo?: string | null;
  lastInvoiceDate?: string | null;
  lastUnitRate?: number | null;
  lastDiscountPercent?: number | null;
  lastMrpRupees?: number | null;
  billCount: number;
  copiesBought: number;
  preferred: boolean;
  demo: boolean;
  updatedAt?: string | null;
}

export interface BookSourceInput {
  bookId?: number | null;
  isbn13?: string | null;
  supplierId?: number | null;
  distributorName?: string | null;
  publisherName?: string | null;
  lastInvoiceDate?: string | null;
  lastUnitRate?: number | null;
  lastDiscountPercent?: number | null;
  preferred?: boolean;
}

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
  unitNetRate?: number | null;
  genre?: string | null;
  coverImageUrl?: string | null;
}

export interface InvoiceInput {
  supplierId?: number | null;
  billNumber?: string | null;
  billDate?: string | null;
  /** Distributor as printed on the bill header ('' clears it). */
  distributorName?: string | null;
  /** Publisher in the bill header ('' clears it). */
  publisherName?: string | null;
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
  unitNetRate?: number | null;
  genre?: string | null;
  coverImageUrl?: string | null;
  matchedBookId?: number | null;
  matchedTitle?: string | null;
  matchedStock?: number | null;
  matchedSourceCount?: number | null;
  bookId?: number | null;
  /** CREATED = new title seeded at 0 pending audit; MATCHED = already in the catalogue, count untouched; ADDED = older bills that added stock. */
  commitResult?: 'ADDED' | 'CREATED' | 'MATCHED' | null;
}

export interface PurchaseInvoice {
  id: number;
  supplierId?: number | null;
  supplierName?: string | null;
  billNumber?: string | null;
  billDate?: string | null;
  distributorName?: string | null;
  publisherName?: string | null;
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
  /** Invoice ID registry state (null when the bill has no number). */
  registryStatus?: InvoiceRegistryStatus | null;
  /** Set on a draft whose supplier + bill number was already added to stock: it cannot be committed. */
  duplicateOf?: InvoiceDuplicate | null;
  duplicateMessage?: string | null;
}

export type InvoiceRegistryStatus = 'STAGED' | 'FLAGGED' | 'PROCESSED';

/** The bill already in the registry that a new scan matches on (supplier, invoice number). */
export interface InvoiceDuplicate {
  registryId: number;
  /** The original intake bill (null when the number was imported from a sheet). */
  originalInvoiceId?: number | null;
  invoiceId: string;
  supplierName?: string | null;
  invoiceDate?: string | null;
  ingestedAt?: string | null;
  lineCount?: number | null;
  totalAmount?: number | null;
}

export interface InvoiceRegistryEntry {
  id: number;
  invoiceId: string;
  supplierId?: number | null;
  supplierName?: string | null;
  invoiceDate?: string | null;
  totalAmount?: number | null;
  lineCount?: number | null;
  scannedAt: string;
  processedAt?: string | null;
  status: InvoiceRegistryStatus;
  purchaseInvoiceId?: number | null;
  duplicateOfId?: number | null;
  entrySource: 'INTAKE' | 'IMPORT';
}

export interface InvoiceDuplicateCheck { duplicate: InvoiceDuplicate | null; message: string | null }

/** Whether Gemini bill reading is switched on (GEMINI_API_KEY set on the server). */
export interface InvoiceAiStatus { configured: boolean; model: string }

export type RestockStatus = 'DRAFT' | 'APPROVED' | 'SENT' | 'CANCELLED';

/** A supplier a restock line can be switched to, from the ISBN's sources. */
export interface RestockLineSource {
  supplierId: number;
  supplierName: string;
  publisherName?: string | null;
  lastUnitRate?: number | null;
  lastInvoiceDate?: string | null;
  preferred: boolean;
}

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
  publisherName?: string | null;
  lastUnitRate?: number | null;
  sources?: RestockLineSource[] | null;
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
  /** Titles seeded from bills that still need a shelf count (Zero-Stock Master). */
  pendingAudit: number;
  pendingInvoices: number;
  restockDrafts: number;
  restockApproved: number;
  nextRestockRun: string;
  reviewWhatsappUrl?: string | null;
}

