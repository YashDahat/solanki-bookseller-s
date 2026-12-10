package com.webappfoundation.site.requests;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** POST body for a follow-up message on an Ask Anand request (reader or Anand). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteRequestMessageInput {
    private String body;
}
