package com.webappfoundation.site.purchasing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** What Gemini read off a distributor bill (image/PDF -> JSON). Every field may be null when unreadable. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteExtractedInvoice {
    private String invoiceNo;
    /** YYYY-MM-DD when the model could read it. */
    private String invoiceDate;
    private String distributorName;
    /** Publisher named in the bill header (null when lines name their own publishers). */
    private String publisherName;
    @Builder.Default
    private List<SiteExtractedInvoiceLine> lines = new ArrayList<>();
}
