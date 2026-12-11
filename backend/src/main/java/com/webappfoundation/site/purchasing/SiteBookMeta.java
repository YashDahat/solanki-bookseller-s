package com.webappfoundation.site.purchasing;

/** Public book metadata found for an ISBN (Google Books, then Open Library). Any field may be null. */
public record SiteBookMeta(String title, String author, String publisher, String coverUrl) {
}
