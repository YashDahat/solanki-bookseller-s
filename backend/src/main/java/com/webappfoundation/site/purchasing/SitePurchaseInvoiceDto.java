package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SitePurchaseInvoiceDto {
    private Long id;
    private Long supplierId;
    private String supplierName;
    private String billNumber;
    private LocalDate billDate;
    private String distributorName;
    private String publisherName;
    private String sourceType;
    private boolean aiExtracted;
    private SitePurchaseInvoiceStatus status;
    private String notes;
    private int lineCount;
    private int totalCopies;
    private int newBooks;
    /** Sum of the printed net values (lines without one are left out). */
    private BigDecimal netValueTotal;
    private Instant createdAt;
    private Instant committedAt;
    private List<SitePurchaseInvoiceLineDto> lines;
}
