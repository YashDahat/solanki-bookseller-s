package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** One title row read off a distributor bill. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteExtractedInvoiceLine {
    private String isbn13;
    private String title;
    private String publisher;
    private String author;
    private String hsnCode;
    private Integer quantity;
    private BigDecimal unitMrp;
    private BigDecimal discountPercent;
    private BigDecimal netValue;
    /** Net purchase rate per copy, when printed. */
    private BigDecimal unitNetRate;
}
