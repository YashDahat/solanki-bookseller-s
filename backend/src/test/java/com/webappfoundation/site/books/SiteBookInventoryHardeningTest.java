package com.webappfoundation.site.books;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Adversarial tests for the BOOK inventory count — the "try to break it" cases a real shop hits:
 * overselling, negative stock, zero/negative receipts, the 100k cap, and ISBN-10/ISBN-13 duplication
 * when the same title is re-entered. Single-threaded here; concurrency is in {@link SiteBookConcurrencyTest}.
 *
 * <p>Two valid ISBN pairs are used so checksum validation ({@code SiteValidation.toIsbn13}) passes:
 * 9780306406157 ⇄ ISBN-10 0306406152, and 9780134685991.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SiteBookInventoryHardeningTest {

    private static final String ISBN13 = "9780306406157";
    private static final String ISBN10 = "0306406152"; // same book as ISBN13
    private static final String ISBN13_B = "9780134685991";

    @Autowired SiteBookService service;
    @Autowired SiteBookRepository repository;
    @Autowired SiteBookInventoryProvider inventory;

    // ── Receiving copies (the stock-in desk) ──

    @Test
    void receiveRejectsZeroCopies() {
        SiteBook b = saveTracked("recv-zero", ISBN13, 10);
        assertThatThrownBy(() -> service.receive(new SiteStockReceiveRequest(ISBN13, 0)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Copies must be between 1");
        assertThat(stockOf(b)).isEqualTo(10); // untouched
    }

    @Test
    void receiveRejectsNegativeCopies() {
        saveTracked("recv-neg", ISBN13, 10);
        assertThatThrownBy(() -> service.receive(new SiteStockReceiveRequest(ISBN13, -5)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Copies must be between 1");
    }

    @Test
    void receiveRejectsAbsurdlyLargeCopies() {
        saveTracked("recv-huge", ISBN13, 10);
        // MAX_RECEIVE is 500 per scan; a fat-fingered 99999 must not go through.
        assertThatThrownBy(() -> service.receive(new SiteStockReceiveRequest(ISBN13, 99_999)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Copies must be between 1");
    }

    @Test
    void receiveClampsAtMaxStockAndNeverOverflows() {
        // 99_800 + 500 = 100_300, but the cap is 100_000 → clamps, no overflow.
        SiteBook b = saveTracked("recv-cap", ISBN13, 99_800);
        service.receive(new SiteStockReceiveRequest(ISBN13, 500));
        assertThat(stockOf(b)).isEqualTo(100_000);
    }

    @Test
    void receiveUnknownIsbnReportsNotFoundWithoutCreating() {
        long before = repository.count();
        var result = service.receive(new SiteStockReceiveRequest(ISBN13_B, 3));
        assertThat(result.get("found")).isEqualTo(false);
        assertThat(repository.count()).isEqualTo(before); // receive never creates a book
    }

    // ── Overselling / negative stock (reservation path used by online orders) ──

    @Test
    void reserveMoreThanOnHandIsRejectedAndStockStaysPut() {
        SiteBook b = saveTracked("oversell", ISBN13, 3);
        assertThatThrownBy(() -> inventory.reserve(b.getId(), null, null, 5))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("left of"); // "Only 3 left of ..."
        assertThat(stockOf(b)).isEqualTo(3); // never partially decremented, never negative
    }

    @Test
    void reservingTheLastCopyWorksThenTheNextSaleIsOutOfStock() {
        SiteBook b = saveTracked("last-copy", ISBN13, 1);
        inventory.reserve(b.getId(), null, null, 1);
        assertThat(stockOf(b)).isZero();

        assertThatThrownBy(() -> inventory.reserve(b.getId(), null, null, 1))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("out of stock");
        assertThat(stockOf(b)).isZero(); // stays at 0, does NOT go to -1
    }

    @Test
    void releaseGivesCopiesBackAfterAReservation() {
        SiteBook b = saveTracked("release", ISBN13, 4);
        inventory.reserve(b.getId(), null, null, 2);
        assertThat(stockOf(b)).isEqualTo(2);
        inventory.release(b.getId(), null, null, 2);
        assertThat(stockOf(b)).isEqualTo(4);
    }

    /**
     * FINDING (documented, not asserted as a bug fix): {@code release}/{@code increment} has no upper
     * bound, unlike {@code receive} which clamps at MAX_STOCK (100k). A large release on a near-full book
     * can push the count past the cap. Kept as a guard-rail test so a future cap on increment is noticed.
     */
    @Test
    void releaseCanPushStockPastTheReceiveCap() {
        SiteBook b = saveTracked("release-cap", ISBN13, 99_999);
        inventory.release(b.getId(), null, null, 500);
        assertThat(stockOf(b)).isEqualTo(100_499); // > MAX_STOCK: increment bypasses the clamp
    }

    // ── Negative stock via admin edit / create ──

    @Test
    void creatingABookWithNegativeStockIsRejected() {
        SiteBookUpsertRequest req = validReq("neg-create", ISBN13);
        req.setStockTracked(true);
        req.setStockOnHand(-5);
        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Stock must be between 0");
    }

    @Test
    void creatingABookWithStockOverTheCapIsRejected() {
        SiteBookUpsertRequest req = validReq("over-cap-create", ISBN13);
        req.setStockTracked(true);
        req.setStockOnHand(100_001);
        assertThatThrownBy(() -> service.create(req))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Stock must be between 0");
    }

    // ── Duplicate titles when the same stock is re-entered under a different ISBN form ──

    @Test
    void sameBookUnderIsbn10AndIsbn13IsRejectedAsDuplicate() {
        service.create(validReq("dup-13", ISBN13)); // stored normalised to ISBN-13
        SiteBookUpsertRequest asIsbn10 = validReq("dup-10", ISBN10); // ISBN-10 of the SAME book
        var ex = catchThrowableOfType(() -> service.create(asIsbn10), ResponseStatusException.class);
        assertThat(ex).isNotNull();
        assertThat(ex.getReason()).contains("Another book already has this ISBN");
    }

    // ── Helpers ──

    private SiteBook saveTracked(String slug, String isbn13, int stock) {
        Instant now = Instant.now();
        return repository.save(SiteBook.builder()
                .slug(slug).title("Title " + slug).author("Author")
                .isbn13(isbn13)
                .genre(SiteBookGenre.LITERARY_FICTION).format(SiteBookFormat.PAPERBACK)
                .priceRupees(100).mrpRupees(100).shelfStatus(SiteShelfStatus.ON_SHELF)
                .stockTracked(true).stockOnHand(stock).lowStockThreshold(2)
                .createdAt(now).updatedAt(now)
                .build());
    }

    private SiteBookUpsertRequest validReq(String slug, String isbn) {
        SiteBookUpsertRequest r = new SiteBookUpsertRequest();
        r.setTitle("Title " + slug);
        r.setAuthor("Author");
        r.setIsbn13(isbn);
        r.setGenre(SiteBookGenre.LITERARY_FICTION);
        r.setFormat(SiteBookFormat.PAPERBACK);
        r.setPriceRupees(100);
        r.setMrpRupees(100);
        r.setShelfStatus(SiteShelfStatus.ON_SHELF);
        r.setSlug(slug);
        return r;
    }

    /**
     * Reads the DB value directly (scalar query), not the entity, because the inventory provider mutates
     * stock with bulk {@code @Modifying} updates that do not refresh the test transaction's first-level cache.
     */
    private int stockOf(SiteBook b) {
        Integer s = repository.currentStock(b.getId());
        return s == null ? 0 : s;
    }
}
