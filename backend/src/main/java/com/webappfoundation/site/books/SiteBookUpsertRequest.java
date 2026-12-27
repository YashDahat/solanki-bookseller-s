package com.webappfoundation.site.books;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Admin create/update body for a book. Stock fields are optional (null = unchanged). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteBookUpsertRequest {
    private String slug;
    private String title;
    private String author;
    private String isbn13;
    private SiteBookGenre genre;
    private SiteBookFormat format;
    private Integer priceRupees;
    private Integer mrpRupees;
    private SiteShelfStatus shelfStatus;
    private String shelfLocation;
    private String staffNote;
    private String coverImageUrl;
    private Boolean featured;
    private Boolean active;
    private Boolean demo;
    private Boolean stockTracked;
    private Integer stockOnHand;
    private Integer lowStockThreshold;
    /** Server-side only (bill seeding); null = unchanged. */
    private Boolean pendingAudit;
}
