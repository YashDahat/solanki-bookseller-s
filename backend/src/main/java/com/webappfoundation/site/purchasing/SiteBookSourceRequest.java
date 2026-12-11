package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Add / edit a book source by hand. Give bookId or isbn13; give a supplierId and/or a distributorName. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteBookSourceRequest {
    private Long bookId;
    private String isbn13;
    private Long supplierId;
    private String distributorName;
    private String publisherName;
    /** YYYY-MM-DD */
    private String lastInvoiceDate;
    private BigDecimal lastUnitRate;
    private BigDecimal lastDiscountPercent;
    private Boolean preferred;
}
