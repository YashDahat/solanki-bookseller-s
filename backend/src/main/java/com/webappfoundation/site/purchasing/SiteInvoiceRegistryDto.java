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
public class SiteInvoiceRegistryDto {
    private Long id;
    private String invoiceId;
    private Long supplierId;
    private String supplierName;
    private LocalDate invoiceDate;
    private BigDecimal totalAmount;
    private Integer lineCount;
    private Instant scannedAt;
    private Instant processedAt;
    private SiteInvoiceRegistryStatus status;
    private Long purchaseInvoiceId;
    private Long duplicateOfId;
    private String entrySource;
}
