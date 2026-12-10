package com.webappfoundation.site.requests;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteRequestMessageDto {
    private Long id;
    private SiteRequestMessageAuthor author;
    private String body;
    private Instant createdAt;
}
