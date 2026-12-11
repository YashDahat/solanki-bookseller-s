package com.webappfoundation.site.counter;

/** How a walk-in paid at the counter. RAZORPAY = UPI/card through Razorpay checkout, verified server-side. */
public enum SiteCounterPaymentMethod {
    CASH,
    UPI,
    RAZORPAY
}
