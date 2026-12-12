package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** One bill line as captured / corrected on the verification desk. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SitePurchaseInvoiceLineInput {
    private String isbn;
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
}
