package com.webappfoundation.site.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Single-row, admin-editable shop settings (delivery, WhatsApp, reply-by hour, counter UPI). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_shop_setting")
public class SiteShopSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "delivery_enabled", nullable = false)
    @Builder.Default
    private boolean deliveryEnabled = true;

    @Column(name = "delivery_fee_rupees", nullable = false)
    @Builder.Default
    private int deliveryFeeRupees = 0;

    @Column(name = "delivery_pin_prefix", nullable = false, length = 6)
    @Builder.Default
    private String deliveryPinPrefix = "411";

    @Column(name = "whatsapp_number", nullable = false, length = 20)
    @Builder.Default
    private String whatsappNumber = "919422515882";

    @Column(name = "reply_by_hour", nullable = false)
    @Builder.Default
    private int replyByHour = 11;

    /** Counter UPI VPA (admin only; never on the public shop-info endpoint). */
    @Column(name = "upi_id", length = 80)
    private String upiId;

    @Column(name = "upi_payee_name", length = 60)
    private String upiPayeeName;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
