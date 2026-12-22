package com.webappfoundation.site.purchasing;

/**
 * Ledger state of one distributor bill number. STAGED: a draft with this number is being verified.
 * FLAGGED: a scan whose (supplier, invoice number) matches a bill already added to stock — it can never be committed.
 * PROCESSED: the bill's stock has been added (or the number was imported as already taken in).
 */
public enum SiteInvoiceRegistryStatus {
    STAGED,
    FLAGGED,
    PROCESSED
}
