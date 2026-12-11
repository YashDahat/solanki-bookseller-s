package com.webappfoundation.site.counter;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A Razorpay order opened for the counter cart; the amount is computed server-side from DB prices. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteCounterRazorpayOrderDto {
    private String gatewayOrderId;
    private String keyId;
    /** In paise. */
    private int amount;
    private String currency;
    private int totalRupees;
    private int subtotalRupees;
    private int discountRupees;
    /** True when no Razorpay keys are configured (demo gateway): the client skips the hosted modal. */
    private boolean demo;
}
