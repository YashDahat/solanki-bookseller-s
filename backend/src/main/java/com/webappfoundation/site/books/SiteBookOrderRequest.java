package com.webappfoundation.site.books;

import com.webappfoundation.dto.CartLineInput;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * POST /api/v1/book-orders body: the BOOK cart lines + the order details. {@code connectorSelections}
 * may carry only "loyalty.coins" / "loyalty.discount"; the delivery fee is applied server-side.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteBookOrderRequest {
    private List<CartLineInput> items;
    private SiteFulfilment fulfilment;
    private LocalDate pickupDate;
    private SitePickupWindow pickupWindow;
    private Long addressId;
    private String whatsappPhone;
    private String giftNote;
    private Map<String, String> connectorSelections;
}
