package com.webappfoundation.site.purchasing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One publisher / distributor a book (keyed by its ISBN-13) has been bought from. A book can have many sources;
 * at most one is preferred, and the preferred source's supplier is where the restock engine routes the title.
 * Rows are appended / updated by committed distributor bills, never overwritten by a single publisher string.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_book_source",
        uniqueConstraints = @UniqueConstraint(name = "uk_site_book_source_key", columnNames = {"book_id", "source_key"}))
public class SiteBookSource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(name = "isbn13", length = 13)
    private String isbn13;

    /** Supplier record this source maps to (null when the distributor is not set up as a supplier yet). */
    @Column(name = "supplier_id")
    private Long supplierId;

    /** Distributor name as printed on the bill (e.g. India Book Distributors, Pune). */
    @Column(name = "distributor_name", length = 120)
    private String distributorName;

    @Column(name = "publisher_name", length = 120)
    private String publisherName;

    /** Dedup key: supplier (or distributor name) + publisher, normalised. Unique per book. */
    @Column(name = "source_key", nullable = false, length = 260)
    private String sourceKey;

    @Column(name = "last_invoice_id")
    private Long lastInvoiceId;

    @Column(name = "last_invoice_no", length = 40)
    private String lastInvoiceNo;

    @Column(name = "last_invoice_date")
    private LocalDate lastInvoiceDate;

    /** Last net purchase rate per copy (INR). */
    @Column(name = "last_unit_rate", precision = 10, scale = 2)
    private BigDecimal lastUnitRate;

    @Column(name = "last_discount_percent", precision = 5, scale = 2)
    private BigDecimal lastDiscountPercent;

    @Column(name = "last_mrp_rupees")
    private Integer lastMrpRupees;

    @Column(name = "bill_count", nullable = false)
    @Builder.Default
    private int billCount = 0;

    @Column(name = "copies_bought", nullable = false)
    @Builder.Default
    private int copiesBought = 0;

    @Column(name = "preferred_source", nullable = false)
    @Builder.Default
    private boolean preferred = false;

    @Column(name = "demo", nullable = false)
    @Builder.Default
    private boolean demo = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
