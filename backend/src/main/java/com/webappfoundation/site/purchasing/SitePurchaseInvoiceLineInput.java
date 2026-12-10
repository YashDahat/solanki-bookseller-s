package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One bill line as captured / corrected on the verification desk. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SitePurchaseInvoiceLineInput {
    private String isbn;
    private String hsnCode;
    private String title;
    private String author;
    private Integer quantity;
    private Integer mrpRupees;
    private String genre;
    private String coverImageUrl;
}
