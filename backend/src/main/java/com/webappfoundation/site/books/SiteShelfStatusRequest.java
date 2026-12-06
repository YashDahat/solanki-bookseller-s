package com.webappfoundation.site.books;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteShelfStatusRequest {
    private SiteShelfStatus shelfStatus;
}
