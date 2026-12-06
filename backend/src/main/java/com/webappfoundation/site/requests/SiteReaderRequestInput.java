package com.webappfoundation.site.requests;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Body of draft-validate and of POST /api/v1/reader-requests. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteReaderRequestInput {
    private SiteRequestType requestType;
    private String lastLoved;
    private String favouriteAuthors;
    private String genres;
    private SiteReadingFor readingFor;
    private Integer childAge;
    private SiteRequestBudget budget;
    private SiteRequestLanguage language;
    private String title;
    private String author;
    private String isbn;
    private String edition;
    private Integer copies;
    private String contactPhone;
    private Boolean preferWhatsapp;
    private String notes;
}
