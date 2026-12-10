package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteSupplierDto {
    private Long id;
    private String supplierName;
    private String marketArea;
    private String contactName;
    private String whatsappNumber;
    private String contactEmail;
    private String supplierNotes;
    private boolean active;
    private boolean demo;
    private int bookCount;
    private Instant createdAt;
    private Instant updatedAt;
}
