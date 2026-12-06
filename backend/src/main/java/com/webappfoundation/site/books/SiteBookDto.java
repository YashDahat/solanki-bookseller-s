package com.webappfoundation.site.books;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/** Public + admin shape of a book. {@code related} is only set on the detail endpoint. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteBookDto {
    private Long id;
    private String itemType;
    private String slug;
    private String title;
    private String author;
    private String isbn13;
    private SiteBookGenre genre;
    private String genreLabel;
    private SiteBookFormat format;
    private Integer priceRupees;
    private Integer mrpRupees;
    private SiteShelfStatus shelfStatus;
    private Instant shelfUpdatedAt;
    private String shelfLocation;
    private String staffNote;
    private String coverImageUrl;
    private boolean featured;
    private boolean active;
    private boolean demo;
    private boolean orderable;
    private String workflowCode;
    private Instant createdAt;
    private Instant updatedAt;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<SiteBookDto> related;
}
