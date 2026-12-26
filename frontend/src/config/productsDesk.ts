// Products desk settings for the stall.
import type { InvoiceDuplicate, InvoiceRegistryStatus } from '@/types/productsDesk';

/** Corridor discount offered at the counter, percent off the whole sale (server caps at 30). */
export const CORRIDOR_DISCOUNT_PERCENT = 10;

export const BOOK_GENRES = ['GRAPHIC_NOVELS_MANGA', 'BOX_SETS', 'LITERARY_FICTION', 'BESTSELLERS', 'SELF_HELP', 'CHILDRENS', 'NON_FICTION', 'MARATHI'];
export const BOOK_FORMATS = ['PAPERBACK', 'HARDCOVER', 'BOX_SET'];
export const prettyEnum = (v: string) => v.replace(/_/g, ' ').toLowerCase();

/** Invoice ID registry states, in the words used on the desk. */
export const REGISTRY_STATUS_LABEL: Record<InvoiceRegistryStatus, string> = {
  STAGED: 'Being verified',
  FLAGGED: 'Duplicate blocked',
  PROCESSED: 'In stock',
};

const shownDate = (iso?: string | null) =>
  iso ? new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'Asia/Kolkata' }) : null;

/** "Duplicate Invoice Detected: Invoice #X from Y was already ingested on D with N line items. Stock will not be added twice." */
export function duplicateText(d: InvoiceDuplicate): string {
  const on = shownDate(d.ingestedAt);
  const lines = d.lineCount == null ? '' : ` with ${d.lineCount} line item${d.lineCount === 1 ? '' : 's'}`;
  return `Duplicate Invoice Detected: Invoice #${d.invoiceId}${d.supplierName ? ` from ${d.supplierName}` : ''} was already ingested${on ? ` on ${on}` : ''}${lines}. Stock will not be added twice.`;
}
