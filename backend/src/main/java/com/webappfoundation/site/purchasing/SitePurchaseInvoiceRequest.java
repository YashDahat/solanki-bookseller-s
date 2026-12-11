package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Create / update body for a draft bill. billDate is YYYY-MM-DD. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SitePurchaseInvoiceRequest {
    private Long supplierId;
    private String billNumber;
    private String billDate;
    /** Distributor as printed on the bill header (null keeps what is saved). */
    private String distributorName;
    /** Publisher in the bill header (null keeps what is saved). */
    private String publisherName;
    private String sourceType;
    private String notes;
    private List<SitePurchaseInvoiceLineInput> lines;
}
