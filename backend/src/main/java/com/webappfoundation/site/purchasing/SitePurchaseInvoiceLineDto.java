package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SitePurchaseInvoiceLineDto {
    private Long id;
    private Integer lineNo;
    private String isbn13;
    private String hsnCode;
    private String title;
    private String author;
    private String publisher;
    private Integer quantity;
    private Integer mrpRupees;
    private BigDecimal discountPercent;
    private BigDecimal netValue;
    private BigDecimal unitNetRate;
    private String genre;
    private String coverImageUrl;
    /** Catalogue book this ISBN already matches (null = will be created on commit). */
    private Long matchedBookId;
    private String matchedTitle;
    private Integer matchedStock;
    /** How many publisher/distributor sources the matched book already has. */
    private Integer matchedSourceCount;
    private Long bookId;
    private String commitResult;
}
