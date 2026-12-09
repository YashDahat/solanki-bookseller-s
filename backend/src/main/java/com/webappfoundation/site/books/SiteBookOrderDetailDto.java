package com.webappfoundation.site.books;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteBookOrderDetailDto {
    private Long orderId;
    private SiteFulfilment fulfilment;
    private LocalDate pickupDate;
    private SitePickupWindow pickupWindow;
    private String pickupWindowLabel;
    private Long addressId;
    private String deliveryPincode;
    private String whatsappPhone;
    private String giftNote;
    private Instant createdAt;
}
