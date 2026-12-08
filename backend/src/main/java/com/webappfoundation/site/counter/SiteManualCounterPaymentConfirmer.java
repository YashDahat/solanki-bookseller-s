package com.webappfoundation.site.counter;

import org.springframework.stereotype.Component;

/** Default: staff confirm cash/UPI at the counter by hand; no gateway call. */
@Component
public class SiteManualCounterPaymentConfirmer implements SiteCounterPaymentConfirmer {

    @Override
    public boolean manual() {
        return true;
    }

    @Override
    public void confirm(SiteCounterPaymentMethod method, int totalRupees, String saleNumber) {
        // Staff-confirmed: nothing to verify.
    }
}
