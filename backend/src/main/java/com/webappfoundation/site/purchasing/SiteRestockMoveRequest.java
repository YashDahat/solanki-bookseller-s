package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Move one draft restock line to another supplier's draft order; optionally make that supplier preferred. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteRestockMoveRequest {
    private Long supplierId;
    private Boolean makePreferred;
}
