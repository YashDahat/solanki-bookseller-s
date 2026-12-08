package com.webappfoundation.site.counter;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One requested line: which book and how many (price always comes from the DB). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteCounterSaleItemInput {
    private Long bookId;
    private Integer quantity;
}
