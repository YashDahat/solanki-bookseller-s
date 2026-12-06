package com.webappfoundation.site.books;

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
import java.time.LocalDate;

/** Extra details captured with a book order (pickup date/window, delivery PIN, WhatsApp, gift note). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "site_book_order_detail",
        uniqueConstraints = @UniqueConstraint(name = "uk_site_book_order_detail_order", columnNames = {"order_id"}))
public class SiteBookOrderDetail {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "user_id", nullable = false)
    private Integer userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "fulfilment", nullable = false, length = 20)
    private SiteFulfilment fulfilment;

    @Column(name = "pickup_date")
    private LocalDate pickupDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "pickup_window", length = 20)
    private SitePickupWindow pickupWindow;

    @Column(name = "address_id")
    private Long addressId;

    @Column(name = "delivery_pincode", length = 6)
    private String deliveryPincode;

    @Column(name = "whatsapp_phone", length = 10)
    private String whatsappPhone;

    @Column(name = "gift_note", length = 200)
    private String giftNote;

    @Column(name = "created_at")
    private Instant createdAt;
}
