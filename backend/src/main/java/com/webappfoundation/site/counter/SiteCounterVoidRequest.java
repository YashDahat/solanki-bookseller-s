package com.webappfoundation.site.counter;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** POST /api/v1/admin/counter-sales/{id}/void body. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteCounterVoidRequest {
    private String reason;
}
