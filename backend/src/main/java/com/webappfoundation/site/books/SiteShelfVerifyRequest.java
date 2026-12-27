package com.webappfoundation.site.books;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Shelf verification (Zero-Stock Master): find the book by {@code bookId} or a scanned {@code isbn}, then either
 * add copies counted on the rack ({@code addCopies}, +1/+2/...) or set the exact live count ({@code setCount}).
 * Exactly one of addCopies / setCount.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SiteShelfVerifyRequest {
    private Long bookId;
    private String isbn;
    private Integer addCopies;
    private Integer setCount;
}
