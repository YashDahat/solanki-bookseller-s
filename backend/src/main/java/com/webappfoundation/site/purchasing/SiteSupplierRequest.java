package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Admin create/update body for a supplier. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteSupplierRequest {
    private String supplierName;
    private String marketArea;
    private String contactName;
    private String whatsappNumber;
    private String contactEmail;
    private String supplierNotes;
    private Boolean active;
    private Boolean demo;
}
