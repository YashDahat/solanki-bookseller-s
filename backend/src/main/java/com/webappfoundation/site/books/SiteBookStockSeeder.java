package com.webappfoundation.site.books;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Gives demo books a starting count once: only rows whose stockTracked is still null (never tracked) are
 * touched, so stock an admin has set is never overwritten. ON_SHELF → tracked, 5 copies (box sets 2, so the
 * LOW state is demoable); anything else → explicitly untracked.
 */
@Component
public class SiteBookStockSeeder {

    private static final Logger log = LoggerFactory.getLogger(SiteBookStockSeeder.class);

    private final SiteBookRepository repository;

    public SiteBookStockSeeder(SiteBookRepository repository) {
        this.repository = repository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(20)
    public void seed() {
        try {
            int tracked = 0;
            for (SiteBook b : repository.findByDemoTrue()) {
                if (b.getStockTracked() != null) continue;
                if (b.getShelfStatus() == SiteShelfStatus.ON_SHELF) {
                    b.setStockTracked(true);
                    b.setStockOnHand(b.getFormat() == SiteBookFormat.BOX_SET ? 2 : 5);
                    tracked++;
                } else {
                    b.setStockTracked(false);
                    if (b.getStockOnHand() == null) b.setStockOnHand(0);
                }
                if (b.getLowStockThreshold() == null) b.setLowStockThreshold(SiteBook.DEFAULT_LOW_STOCK_THRESHOLD);
                b.setUpdatedAt(Instant.now());
                repository.save(b);
            }
            if (tracked > 0) log.info("Seeded starting stock on {} demo book(s)", tracked);
        } catch (Exception e) {
            log.error("Demo stock seeding failed: {}", e.getMessage());
        }
    }
}
