package com.webappfoundation.site.counter;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteCounterSaleDto {
    private Long id;
    private String saleNumber;
    private Instant createdAt;
    private SiteCounterPaymentMethod paymentMethod;
    private SiteCounterSaleStatus status;
    private Integer totalRupees;
    private Integer subtotalRupees;
    private Integer discountPercent;
    private Integer discountRupees;
    private String customerPhone;
    /** Razorpay payment id for RAZORPAY sales (for refunds from the Razorpay dashboard). */
    private String gatewayPaymentId;
    private String voidReason;
    private List<SiteCounterSaleLineDto> items;
    private String receiptWhatsappUrl;
}
