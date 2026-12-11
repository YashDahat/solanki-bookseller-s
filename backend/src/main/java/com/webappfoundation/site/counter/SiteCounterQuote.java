package com.webappfoundation.site.counter;

import com.webappfoundation.site.books.SiteBook;

import java.util.Map;

/** Server-priced counter cart: merged quantities per book, the books, and the money (rupees). */
public record SiteCounterQuote(Map<Long, Integer> wanted, Map<Long, SiteBook> books, int subtotal,
                               int discountPercent, int discount, int total) {
}
