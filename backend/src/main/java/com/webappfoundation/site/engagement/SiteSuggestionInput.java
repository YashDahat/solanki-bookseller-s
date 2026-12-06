package com.webappfoundation.site.engagement;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Customer submit uses text + area; admin create/update/status also use status + publicNote. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteSuggestionInput {
    private String text;
    private SiteSuggestionArea area;
    private SiteSuggestionStatus status;
    private String publicNote;
}
