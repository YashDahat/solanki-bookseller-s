package com.webappfoundation.site.purchasing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Unique invoice ID registry: one row per distributor bill number seen at intake. Duplicates are matched on the
 * composite (supplier, invoice number), using normalised keys so "IBD/26/104" and "ibd-26-104" are the same bill.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_invoice_registry", indexes = {
        @Index(name = "idx_site_invoice_registry_key", columnList = "invoice_key"),
        @Index(name = "idx_site_invoice_registry_purchase", columnList = "purchase_invoice_id")
})
public class SiteInvoiceRegistryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Bill / invoice number as printed. */
    @Column(name = "invoice_id", nullable = false, length = 40)
    private String invoiceId;

    /** Upper-case letters and digits of the bill number only (match key). */
    @Column(name = "invoice_key", nullable = false, length = 40)
    private String invoiceKey;

    @Column(name = "supplier_id")
    private Long supplierId;

    /** Supplier record name, or the distributor printed on the bill when no supplier is linked. */
    @Column(name = "supplier_name", length = 120)
    private String supplierName;

    /** Normalised supplier record name (match key). */
    @Column(name = "supplier_key", length = 120)
    private String supplierKey;

    /** Normalised distributor name printed on the bill (second match key). */
    @Column(name = "distributor_key", length = 120)
    private String distributorKey;

    @Column(name = "invoice_date")
    private LocalDate invoiceDate;

    @Column(name = "total_amount", precision = 14, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "line_count")
    private Integer lineCount;

    @Column(name = "scanned_at", nullable = false)
    private Instant scannedAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "registry_status", nullable = false, length = 12)
    private SiteInvoiceRegistryStatus status;

    /** The intake bill this row belongs to (null for numbers imported from a sheet). */
    @Column(name = "purchase_invoice_id")
    private Long purchaseInvoiceId;

    /** For FLAGGED rows: the registry row of the bill it duplicates. */
    @Column(name = "duplicate_of_id")
    private Long duplicateOfId;

    /** INTAKE (desk) or IMPORT (bulk upload of bills already taken in). */
    @Column(name = "entry_source", nullable = false, length = 10)
    private String entrySource;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
