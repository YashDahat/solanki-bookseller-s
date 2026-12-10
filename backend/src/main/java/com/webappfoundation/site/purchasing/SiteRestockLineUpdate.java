package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One quantity edit on a draft restock order (0 removes the line). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteRestockLineUpdate {
    private Long lineId;
    private Integer orderQty;
}
