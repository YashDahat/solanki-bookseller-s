package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A supplier a restock line could be routed to, from the book's source directory. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteRestockLineSourceDto {
    private Long supplierId;
    private String supplierName;
    private String publisherName;
    private BigDecimal lastUnitRate;
    private LocalDate lastInvoiceDate;
    private boolean preferred;
}
