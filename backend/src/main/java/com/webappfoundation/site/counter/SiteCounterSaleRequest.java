package com.webappfoundation.site.counter;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** POST /api/v1/admin/counter-sales body. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteCounterSaleRequest {
    private List<SiteCounterSaleItemInput> items;
    /** CASH | UPI */
    private String paymentMethod;
    /** Optional 10-digit Indian mobile (6-9 start) for the WhatsApp receipt. */
    private String customerPhone;
}
