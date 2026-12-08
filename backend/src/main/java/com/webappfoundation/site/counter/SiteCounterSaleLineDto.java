package com.webappfoundation.site.counter;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteCounterSaleLineDto {
    private Long bookId;
    private String title;
    private Integer quantity;
    private Integer unitPriceRupees;
}
