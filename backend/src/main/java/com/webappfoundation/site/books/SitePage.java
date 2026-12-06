package com.webappfoundation.site.books;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Stable JSON page shape: {content, page, size, totalElements, totalPages}. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SitePage<T> {
    private List<T> content;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
}
