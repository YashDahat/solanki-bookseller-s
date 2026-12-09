package com.webappfoundation.site.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** PUT /api/v1/admin/shop-settings body. Null fields are left unchanged; an empty upiId/upiPayeeName clears it. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteShopSettingsRequest {
    private Boolean deliveryEnabled;
    private Integer deliveryFeeRupees;
    private String deliveryPinPrefix;
    private String whatsappNumber;
    private Integer replyByHour;
    private String upiId;
    private String upiPayeeName;
}
