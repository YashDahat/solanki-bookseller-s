package com.webappfoundation.site.books;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The classic oversell race: many buyers reach for the last few copies at the same instant. The atomic
 * conditional decrement ({@code update ... where stockOnHand >= qty}) must guarantee no oversell and a
 * floor of zero, no matter how the threads interleave.
 *
 * <p>NOT {@code @Transactional}: each reservation must commit in its own transaction so the threads
 * genuinely contend on committed rows. The created book is cleaned up in {@link #cleanup()}.
 */
@SpringBootTest
@ActiveProfiles("test")
class SiteBookConcurrencyTest {

    @Autowired SiteBookInventoryProvider inventory;
    @Autowired SiteBookRepository repository;

    private Long bookId;

    @AfterEach
    void cleanup() {
        if (bookId != null) repository.deleteById(bookId);
    }

    @Test
    void concurrentBuyersCannotOversellTheLastCopies() throws Exception {
        int initialStock = 5;
        int buyers = 12;                 // more buyers than copies
        bookId = saveTracked("concurrent-oversell", initialStock);

        ExecutorService pool = Executors.newFixedThreadPool(buyers);
        CountDownLatch startGun = new CountDownLatch(1);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < buyers; i++) {
            tasks.add(buyOneCopy(startGun));
        }

        List<Future<Boolean>> futures = new ArrayList<>();
        for (Callable<Boolean> t : tasks) futures.add(pool.submit(t));
        startGun.countDown();            // release all threads together

        int sold = 0;
        for (Future<Boolean> f : futures) {
            if (f.get(30, TimeUnit.SECONDS)) sold++;
        }
        pool.shutdownNow();

        int finalStock = repository.findById(bookId).orElseThrow().stockCount();

        assertThat(sold).as("exactly the available copies sell").isEqualTo(initialStock);
        assertThat(finalStock).as("stock lands on zero, never below").isZero();
        assertThat(sold + finalStock).as("conservation: sold + remaining == initial").isEqualTo(initialStock);
    }

    /**
     * Each thread tries to buy one copy. A CONFLICT (out of stock) is a definitive "no copy for me".
     * A transient DB lock contention is retried so the invariant under test is overselling, not H2
     * lock-timeout flakiness.
     */
    private Callable<Boolean> buyOneCopy(CountDownLatch startGun) {
        return () -> {
            startGun.await();
            for (int attempt = 0; attempt < 100; attempt++) {
                try {
                    inventory.reserve(bookId, null, null, 1);
                    return true;                      // got a copy
                } catch (ResponseStatusException soldOut) {
                    return false;                     // genuinely out of stock
                } catch (RuntimeException transientLock) {
                    Thread.sleep(2);                  // DB contention: back off and retry
                }
            }
            return false;
        };
    }

    private Long saveTracked(String slug, int stock) {
        Instant now = Instant.now();
        SiteBook b = repository.save(SiteBook.builder()
                .slug(slug + "-" + System.nanoTime())
                .title("Title " + slug).author("Author")
                .genre(SiteBookGenre.LITERARY_FICTION).format(SiteBookFormat.PAPERBACK)
                .priceRupees(100).mrpRupees(100).shelfStatus(SiteShelfStatus.ON_SHELF)
                .stockTracked(true).stockOnHand(stock).lowStockThreshold(2)
                .createdAt(now).updatedAt(now)
                .build());
        return b.getId();
    }
}
