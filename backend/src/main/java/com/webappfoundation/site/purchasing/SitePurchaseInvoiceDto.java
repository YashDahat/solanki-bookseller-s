package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
    private String sourceType;
    private SitePurchaseInvoiceStatus status;
    private String notes;
    private int lineCount;
    private int totalCopies;
    private int newBooks;
    private Instant createdAt;
    private Instant committedAt;
    private List<SitePurchaseInvoiceLineDto> lines;
}
