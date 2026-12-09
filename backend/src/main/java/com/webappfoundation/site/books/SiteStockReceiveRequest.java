package com.webappfoundation.site.books;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** POST /api/v1/admin/books/stock/receive body. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteStockReceiveRequest {
    private String isbn;
    private Integer copies;
}
