package com.webappfoundation.site.books;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** A book on (or sourceable for) the stall's shelf. Sellable as itemType "BOOK" on the book_order workflow. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_book", uniqueConstraints = @UniqueConstraint(name = "uk_site_book_slug", columnNames = {"slug"}))
public class SiteBook {

    public static final int DEFAULT_LOW_STOCK_THRESHOLD = 2;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slug", nullable = false, length = 160)
    private String slug;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "author", nullable = false, length = 120)
    private String author;

    @Column(name = "isbn13", length = 13)
    private String isbn13;

    @Enumerated(EnumType.STRING)
    @Column(name = "genre", nullable = false, length = 40)
    private SiteBookGenre genre;

    @Enumerated(EnumType.STRING)
    @Column(name = "book_format", nullable = false, length = 20)
    private SiteBookFormat format;

    @Column(name = "price_rupees", nullable = false)
    private Integer priceRupees;

    @Column(name = "mrp_rupees", nullable = false)
    private Integer mrpRupees;

    @Enumerated(EnumType.STRING)
    @Column(name = "shelf_status", nullable = false, length = 20)
    private SiteShelfStatus shelfStatus;

    @Column(name = "shelf_updated_at")
    private Instant shelfUpdatedAt;

    @Column(name = "shelf_location", length = 80)
    private String shelfLocation;

    @Column(name = "staff_note", length = 280)
    private String staffNote;

    @Column(name = "cover_image_url", length = 500)
    private String coverImageUrl;

    @Column(name = "featured", nullable = false)
    @Builder.Default
    private boolean featured = false;

    @Column(name = "active", nullable = false)
    @Builder.Default
    private boolean active = true;

    @Column(name = "demo", nullable = false)
    @Builder.Default
    private boolean demo = false;

    @Column(name = "workflow_code", nullable = false, length = 40)
    @Builder.Default
    private String workflowCode = "book_order";

    /** Null = never stock-tracked (rows from before stock existed); read via {@link #trackedStock()}. */
    @Column(name = "stock_tracked")
    private Boolean stockTracked;

    /** Copies on hand (online holds already deducted); read via {@link #stockCount()}. */
    @Column(name = "stock_on_hand")
    private Integer stockOnHand;

    /** LOW when 0 &lt; stock &lt;= threshold; read via {@link #threshold()}. */
    @Column(name = "low_stock_threshold")
    private Integer lowStockThreshold;

    /**
     * Zero-Stock Master: true while a title seeded from a distributor bill has not been counted on the shelf yet
     * ("Seeded / Pending audit"). Its stock stays 0 until a shelf verification sets a live count. Null = false.
     */
    @Column(name = "pending_audit")
    private Boolean pendingAudit;

    /** When staff last confirmed this title's live shelf count (shelf sweep, receipt scan or a manual count). */
    @Column(name = "shelf_verified_at")
    private Instant shelfVerifiedAt;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    public boolean trackedStock() {
        return Boolean.TRUE.equals(stockTracked);
    }

    public int stockCount() {
        return stockOnHand == null ? 0 : stockOnHand;
    }

    public int threshold() {
        return lowStockThreshold == null ? DEFAULT_LOW_STOCK_THRESHOLD : lowStockThreshold;
    }

    /** Seeded from a bill and not counted on the shelf yet: never sold, never restocked, never counted as out. */
    public boolean awaitingAudit() {
        return Boolean.TRUE.equals(pendingAudit);
    }

    /** IN_STOCK | LOW | OUT | UNTRACKED. A title pending audit is OUT for buyers (zero phantom stock). */
    public String availability() {
        if (!trackedStock()) return "UNTRACKED";
        int s = stockCount();
        if (s <= 0) return "OUT";
        if (s <= threshold()) return "LOW";
        return "IN_STOCK";
    }
}
