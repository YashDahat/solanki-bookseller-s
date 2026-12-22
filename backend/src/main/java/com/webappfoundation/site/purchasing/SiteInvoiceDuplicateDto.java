package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** The bill already in the registry that a new scan matches on (supplier, invoice number). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteInvoiceDuplicateDto {
    private Long registryId;
    /** The original intake bill (null when the number was imported from a sheet). */
    private Long originalInvoiceId;
    private String invoiceId;
    private String supplierName;
    private LocalDate invoiceDate;
    /** When the original was added to stock. */
    private Instant ingestedAt;
    private Integer lineCount;
    private BigDecimal totalAmount;
}
