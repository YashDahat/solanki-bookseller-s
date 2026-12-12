package com.webappfoundation.site.purchasing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

/** A distributor's bill (GST / computer bill) taken in at the stall. Lines live in {@link SitePurchaseInvoiceLine}. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_purchase_invoice")
public class SitePurchaseInvoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "supplier_id")
    private Long supplierId;

    @Column(name = "bill_number", length = 40)
    private String billNumber;

    @Column(name = "bill_date")
    private LocalDate billDate;

    /** Seller name as printed on the bill header (filled by the Gemini reader, editable on the desk). */
    @Column(name = "distributor_name", length = 120)
    private String distributorName;

    /** Publisher named in the bill header, when the whole bill is for one publisher. Lines may name their own. */
    @Column(name = "publisher_name", length = 120)
    private String publisherName;

    /** PHOTO | PDF | SPREADSHEET | TEXT | SCAN — how the lines were captured. */
    @Column(name = "source_type", length = 20)
    private String sourceType;

    /** True when the lines were read from the bill by Gemini. */
    @Column(name = "ai_extracted")
    private Boolean aiExtracted;

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_status", nullable = false, length = 12)
    private SitePurchaseInvoiceStatus status;

    @Column(name = "invoice_notes", length = 280)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "committed_at")
    private Instant committedAt;

    @Column(name = "created_by_user_id")
    private Integer createdByUserId;
}
