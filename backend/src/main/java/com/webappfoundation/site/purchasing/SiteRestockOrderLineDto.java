package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteRestockOrderLineDto {
    private Long id;
    private Long bookId;
    private String title;
    private String author;
    private String isbn13;
    private Integer onHand;
    private Integer soldLast7;
    private Integer suggestedQty;
    private Integer orderQty;
    /** Publisher this title comes through from the order's supplier (from the ISBN's source directory). */
    private String publisherName;
    /** Last net rate per copy paid to the order's supplier, when known. */
    private BigDecimal lastUnitRate;
    /** Suppliers this ISBN has been bought from (preferred first) — the quick switch on the restock hub. */
    private List<SiteRestockLineSourceDto> sources;
}
