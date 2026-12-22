package com.webappfoundation.site.books;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Demo data for the Zero-Stock Master workflow: two demo titles as if seeded from a distributor bill — in the
 * catalogue at 0 copies, "Seeded / Pending audit" — so the Verify shelf screen has something to sweep.
 * Idempotent: a title is only created when neither its ISBN nor its slug exists yet. Marked demo=true.
 */
@Component
public class SiteBookAuditDemoSeeder {

    private static final Logger log = LoggerFactory.getLogger(SiteBookAuditDemoSeeder.class);

    private final SiteBookRepository repository;

    public SiteBookAuditDemoSeeder(SiteBookRepository repository) {
        this.repository = repository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(25)
    public void seed() {
        try {
            int created = 0;
            if (create("the-psychology-of-money-demo-seeded", "The Psychology of Money", "Morgan Housel",
                    "9789390166268", SiteBookGenre.SELF_HELP, 399)) created++;
            if (create("demo-seeded-title-ibd-bill", "Demo seeded title (from an IBD bill)", "Demo author",
                    "9789386228581", SiteBookGenre.NON_FICTION, 299)) created++;
            if (created > 0) log.info("Seeded {} demo title(s) pending shelf audit", created);
        } catch (Exception e) {
            log.error("Pending-audit demo seeding failed: {}", e.getMessage());
        }
    }

    private boolean create(String slug, String title, String author, String isbn, SiteBookGenre genre, int mrp) {
        if (repository.existsBySlug(slug) || repository.findFirstByIsbn13(isbn).isPresent()) return false;
        Instant now = Instant.now();
        repository.save(SiteBook.builder()
                .slug(slug).title(title).author(author).isbn13(isbn)
                .genre(genre).format(SiteBookFormat.PAPERBACK)
                .priceRupees(mrp).mrpRupees(mrp)
                .shelfStatus(SiteShelfStatus.CAN_SOURCE).shelfUpdatedAt(now)
                .demo(true).active(true)
                .stockTracked(true).stockOnHand(0).lowStockThreshold(SiteBook.DEFAULT_LOW_STOCK_THRESHOLD)
                .pendingAudit(true)
                .createdAt(now).updatedAt(now)
                .build());
        return true;
    }
}
