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
public class SiteRestockOrderDto {
    private Long id;
    private Long supplierId;
    private String supplierName;
    private String supplierArea;
    private boolean supplierHasWhatsapp;
    private SiteRestockOrderStatus status;
    private LocalDate batchDate;
    private String generatedBy;
    private Instant generatedAt;
    private Instant approvedAt;
    private Instant sentAt;
    private int lineCount;
    private int totalCopies;
    private List<SiteRestockOrderLineDto> lines;
    /** wa.me link to the supplier with the order text (null when the supplier has no WhatsApp number). */
    private String supplierWhatsappUrl;
}
