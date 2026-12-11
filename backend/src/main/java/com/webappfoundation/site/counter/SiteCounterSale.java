package com.webappfoundation.site.counter;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** A walk-in sale rung up at the stall (no customer account). Lines live in {@link SiteCounterSaleLine}. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_counter_sale",
        uniqueConstraints = @UniqueConstraint(name = "uk_site_counter_sale_number", columnNames = {"sale_number"}))
public class SiteCounterSale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sale_number", nullable = false, length = 32)
    private String saleNumber;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by_user_id")
    private Integer createdByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 10)
    private SiteCounterPaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private SiteCounterSaleStatus status;

    /** Amount actually collected (after any corridor discount). */
    @Column(name = "total_rupees", nullable = false)
    private Integer totalRupees;

    /** Sum of line prices before discount (null on sales from before discounts existed = totalRupees). */
    @Column(name = "subtotal_rupees")
    private Integer subtotalRupees;

    /** Corridor discount percent applied at the counter (0/null = none). */
    @Column(name = "discount_percent")
    private Integer discountPercent;

    @Column(name = "discount_rupees")
    private Integer discountRupees;

    @Column(name = "customer_phone", length = 10)
    private String customerPhone;

    /** Razorpay order this sale was paid with (RAZORPAY sales only; one sale per gateway order). */
    @Column(name = "gateway_order_id", length = 64)
    private String gatewayOrderId;

    @Column(name = "gateway_payment_id", length = 64)
    private String gatewayPaymentId;

    @Column(name = "void_reason", length = 200)
    private String voidReason;

    @Column(name = "voided_at")
    private Instant voidedAt;
}
