package com.webappfoundation.site.books;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * Public + admin shape of a book. {@code related} is only set on the detail endpoint.
 * Stock: admin responses always carry stockOnHand + lowStockThreshold; public responses carry stockOnHand
 * only when availability is LOW (lowStockThreshold null). stockLeft is set only when availability is LOW.
 * pendingAudit / shelfVerifiedAt are admin-only (null, so omitted, on public responses).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteBookDto {
    private Long id;
    private String itemType;
    private String slug;
    private String title;
    private String author;
    private String isbn13;
    private SiteBookGenre genre;
    private String genreLabel;
    private SiteBookFormat format;
    private Integer priceRupees;
    private Integer mrpRupees;
    private SiteShelfStatus shelfStatus;
    private Instant shelfUpdatedAt;
    private String shelfLocation;
    private String staffNote;
    private String coverImageUrl;
    private boolean featured;
    private boolean active;
    private boolean demo;
    private boolean orderable;
    private String workflowCode;
    private boolean stockTracked;
    private Integer stockOnHand;
    private Integer lowStockThreshold;
    /** IN_STOCK | LOW | OUT | UNTRACKED */
    private String availability;
    private Integer stockLeft;
    /** Admin only: seeded from a bill, shelf count not verified yet. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean pendingAudit;
    /** Admin only: last shelf verification. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Instant shelfVerifiedAt;
    private Instant createdAt;
    private Instant updatedAt;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<SiteBookDto> related;
}
