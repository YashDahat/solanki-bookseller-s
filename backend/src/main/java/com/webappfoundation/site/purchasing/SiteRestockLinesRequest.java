package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** PUT /api/v1/admin/restock-orders/{id}/lines body. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteRestockLinesRequest {
    private List<SiteRestockLineUpdate> lines;
}
