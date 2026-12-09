package com.webappfoundation.site.counter;

/**
 * Payment seam for counter sales. The default {@link SiteManualCounterPaymentConfirmer} trusts the staff
 * member who took cash / saw the UPI credit. A gateway implementation (e.g. a Razorpay dynamic-QR check) can
 * be added later as another bean whose {@link #manual()} returns false; the counter service prefers it.
 */
public interface SiteCounterPaymentConfirmer {

    /** True for the built-in staff-confirmed implementation. */
    boolean manual();

    /**
     * Confirm the payment for a sale about to be recorded. Throw a ResponseStatusException (e.g. 409) to
     * refuse; the whole sale (and its stock deduction) then rolls back.
     */
    void confirm(SiteCounterPaymentMethod method, int totalRupees, String saleNumber);
}
