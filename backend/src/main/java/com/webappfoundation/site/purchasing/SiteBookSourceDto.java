package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteBookSourceDto {
    private Long id;
    private Long bookId;
    private String isbn13;
    private Long supplierId;
    private String supplierName;
    private String distributorName;
    private String publisherName;
    private Long lastInvoiceId;
    private String lastInvoiceNo;
    private LocalDate lastInvoiceDate;
    private BigDecimal lastUnitRate;
    private BigDecimal lastDiscountPercent;
    private Integer lastMrpRupees;
    private int billCount;
    private int copiesBought;
    private boolean preferred;
    private boolean demo;
    private Instant updatedAt;
}
