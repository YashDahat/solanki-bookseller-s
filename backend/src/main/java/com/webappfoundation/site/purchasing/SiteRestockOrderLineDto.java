package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
}
