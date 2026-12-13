package com.webappfoundation.site.counter;

import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookFormat;
import com.webappfoundation.site.books.SiteBookGenre;
import com.webappfoundation.site.books.SiteBookRepository;
import com.webappfoundation.site.books.SiteShelfStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Adversarial tests for selling books over the counter ({@link SiteCounterSaleService}) — the walk-in sale
 * a bookseller rings up all day. These model the real challenges at the till:
 *
 * <ul>
 *   <li>the price must come from the shop's catalogue, never from the customer/client;</li>
 *   <li>you can't sell copies you don't have, and a multi-book sale is all-or-nothing;</li>
 *   <li>some books are "order anything" (untracked) and never run short;</li>
 *   <li>the corridor discount is capped, quantities are sane, the payment method is real;</li>
 *   <li>a returned/mis-rung sale is voided and the copies go back on the shelf — once;</li>
 *   <li>paying by Razorpay: nothing is sold unless the paid amount matches the priced cart.</li>
 * </ul>
 *
 * <p>Failing cases are rejected in pricing/validation BEFORE any stock moves, so they are safe inside a
 * single test transaction. Successful sales read stock back via the scalar {@code currentStock} query
 * (bulk {@code @Modifying} decrements don't refresh the first-level cache).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SiteCounterSaleHardeningTest {

    private static final Integer CLERK = 990001;

    @Autowired SiteCounterSaleService service;
    @Autowired SiteBookRepository repository;

    // ── Pricing & the happy path ──

    @Test
    void aCashSaleDeductsStockAndPricesEntirelyFromTheCatalogue() {
        SiteBook book = saveBook("cash", 150, true, 10, true);
        SiteCounterSaleDto sale = service.create(CLERK, sale("CASH", item(book.getId(), 3)));

        assertThat(sale.getStatus()).isEqualTo(SiteCounterSaleStatus.COMPLETED);
        assertThat(sale.getSubtotalRupees()).isEqualTo(450);   // 150 × 3, from the DB price
        assertThat(sale.getTotalRupees()).isEqualTo(450);
        assertThat(stockOf(book)).isEqualTo(7);                // 10 − 3
    }

    // ── You can't sell copies you don't have ──

    @Test
    void sellingMoreThanOnHandIsRejectedAndNothingIsSold() {
        SiteBook book = saveBook("short", 100, true, 2, true);
        var ex = catchThrowableOfType(
                () -> service.create(CLERK, sale("CASH", item(book.getId(), 5))),
                ResponseStatusException.class);
        assertThat(ex).isNotNull();
        assertThat(ex.getStatusCode().value()).isEqualTo(409);
        assertThat(ex.getReason()).contains("Only 2 left");
        assertThat(stockOf(book)).isEqualTo(2);                // untouched, never negative
    }

    /**
     * The real multi-book challenge: a customer buys three titles, but the last one is short a copy. The
     * WHOLE sale must fail — you never hand over the first two and leave the register half-rung.
     */
    @Test
    void aMultiBookSaleIsAllOrNothingWhenOneTitleIsShort() {
        SiteBook plenty = saveBook("plenty", 100, true, 20, true);
        SiteBook alsoPlenty = saveBook("also", 100, true, 20, true);
        SiteBook short1 = saveBook("one-left", 100, true, 1, true);

        var ex = catchThrowableOfType(
                () -> service.create(CLERK, sale("CASH",
                        item(plenty.getId(), 3), item(alsoPlenty.getId(), 2), item(short1.getId(), 2))),
                ResponseStatusException.class);
        assertThat(ex).isNotNull();
        assertThat(ex.getStatusCode().value()).isEqualTo(409);

        // None of the three titles moved — no partial fulfilment.
        assertThat(stockOf(plenty)).isEqualTo(20);
        assertThat(stockOf(alsoPlenty)).isEqualTo(20);
        assertThat(stockOf(short1)).isEqualTo(1);
    }

    @Test
    void untrackedBooksSellFreelyWithoutMovingAStockCount() {
        // "We can always order it" titles aren't stock-tracked; a big sale must still go through.
        SiteBook book = saveBook("untracked", 250, false, 0, true);
        SiteCounterSaleDto sale = service.create(CLERK, sale("UPI", item(book.getId(), 40)));

        assertThat(sale.getStatus()).isEqualTo(SiteCounterSaleStatus.COMPLETED);
        assertThat(sale.getTotalRupees()).isEqualTo(10_000);   // 250 × 40
        assertThat(stockOf(book)).isZero();                    // untracked: nothing to deduct
    }

    @Test
    void anInactiveOrOutOfCatalogueBookCannotBeSold() {
        SiteBook inactive = saveBook("inactive", 100, true, 10, false);
        assertThatThrownBy(() -> service.create(CLERK, sale("CASH", item(inactive.getId(), 1))))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not available");

        assertThatThrownBy(() -> service.create(CLERK, sale("CASH", item(999_999L, 1))))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not available");
    }

    // ── Cart sanity: quantities, duplicates, discount, payment, phone ──

    @Test
    void theSameTitleAddedTwiceMergesAndStillRespectsThePerBookMax() {
        SiteBook book = saveBook("merge", 100, true, 100, true);
        // 30 + 25 = 55 copies of one title > 50 per-book cap.
        assertThatThrownBy(() -> service.create(CLERK, sale("CASH",
                item(book.getId(), 30), item(book.getId(), 25))))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("per book");
        assertThat(stockOf(book)).isEqualTo(100);
    }

    @Test
    void perLineQuantityMustBeBetweenOneAndFifty() {
        SiteBook book = saveBook("qty", 100, true, 100, true);
        for (int bad : new int[]{0, -1, 51}) {
            assertThatThrownBy(() -> service.create(CLERK, sale("CASH", item(book.getId(), bad))))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasMessageContaining("Quantity must be between 1 and 50");
        }
    }

    @Test
    void theCorridorDiscountIsCappedAtThirtyPercent() {
        SiteBook book = saveBook("disc", 100, true, 10, true);

        SiteCounterSaleRequest over = sale("CASH", item(book.getId(), 1));
        over.setDiscountPercent(31);
        assertThatThrownBy(() -> service.create(CLERK, over))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Discount must be between 0 and 30");

        SiteCounterSaleRequest negative = sale("CASH", item(book.getId(), 1));
        negative.setDiscountPercent(-5);
        assertThatThrownBy(() -> service.create(CLERK, negative))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Discount must be between 0 and 30");
    }

    @Test
    void aValidDiscountComesOffTheWholeSale() {
        SiteBook book = saveBook("disc-ok", 100, true, 10, true);
        SiteCounterSaleRequest req = sale("CASH", item(book.getId(), 4)); // subtotal 400
        req.setDiscountPercent(30);
        SiteCounterSaleDto sale = service.create(CLERK, req);

        assertThat(sale.getSubtotalRupees()).isEqualTo(400);
        assertThat(sale.getDiscountRupees()).isEqualTo(120);   // 30% of 400
        assertThat(sale.getTotalRupees()).isEqualTo(280);
    }

    @Test
    void anEmptyCartIsRejected() {
        assertThatThrownBy(() -> service.create(CLERK, sale("CASH")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Add at least one book");
    }

    @Test
    void anUnknownPaymentMethodIsRejected() {
        SiteBook book = saveBook("pay", 100, true, 10, true);
        assertThatThrownBy(() -> service.create(CLERK, sale("BITCOIN", item(book.getId(), 1))))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("CASH, UPI or RAZORPAY");
        assertThat(stockOf(book)).isEqualTo(10);
    }

    @Test
    void aMalformedCustomerPhoneIsRejected() {
        SiteBook book = saveBook("phone", 100, true, 10, true);
        SiteCounterSaleRequest req = sale("CASH", item(book.getId(), 1));
        req.setCustomerPhone("12345");                         // not a 10-digit 6-9 mobile
        assertThatThrownBy(() -> service.create(CLERK, req))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("10-digit mobile");
        assertThat(stockOf(book)).isEqualTo(10);
    }

    // ── Returns / mis-rings: voiding a sale ──

    @Test
    void voidingASalePutsTheCopiesBackAndCannotBeDoneTwice() {
        SiteBook book = saveBook("void", 100, true, 10, true);
        SiteCounterSaleDto sale = service.create(CLERK, sale("CASH", item(book.getId(), 3)));
        assertThat(stockOf(book)).isEqualTo(7);

        SiteCounterSaleDto voided = service.voidSale(sale.getId(), new SiteCounterVoidRequest("customer returned it"));
        assertThat(voided.getStatus()).isEqualTo(SiteCounterSaleStatus.VOIDED);
        assertThat(stockOf(book)).isEqualTo(10);               // copies restocked

        var ex = catchThrowableOfType(
                () -> service.voidSale(sale.getId(), new SiteCounterVoidRequest("again")),
                ResponseStatusException.class);
        assertThat(ex).isNotNull();
        assertThat(ex.getStatusCode().value()).isEqualTo(409);
        assertThat(stockOf(book)).isEqualTo(10);               // not double-restocked
    }

    @Test
    void voidingOnlyRestocksTheTrackedLines() {
        SiteBook tracked = saveBook("void-tracked", 100, true, 5, true);
        SiteBook untracked = saveBook("void-untracked", 100, false, 0, true);
        SiteCounterSaleDto sale = service.create(CLERK, sale("CASH",
                item(tracked.getId(), 2), item(untracked.getId(), 3)));
        assertThat(stockOf(tracked)).isEqualTo(3);

        service.voidSale(sale.getId(), new SiteCounterVoidRequest("mis-ring"));
        assertThat(stockOf(tracked)).isEqualTo(5);             // tracked copies back
        assertThat(stockOf(untracked)).isZero();               // untracked never had a count to touch
    }

    @Test
    void aVoidNeedsAReason() {
        SiteBook book = saveBook("void-reason", 100, true, 10, true);
        SiteCounterSaleDto sale = service.create(CLERK, sale("CASH", item(book.getId(), 1)));
        assertThatThrownBy(() -> service.voidSale(sale.getId(), new SiteCounterVoidRequest("  ")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("reason");
    }

    // ── Paying by Razorpay: no sale unless the money matches the cart ──

    @Test
    void aRazorpaySaleWithMissingGatewayDetailsSellsNothing() {
        SiteBook book = saveBook("rzp-missing", 100, true, 10, true);
        assertThatThrownBy(() -> service.create(CLERK, sale("RAZORPAY", item(book.getId(), 1))))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Razorpay payment details are missing");
        assertThat(stockOf(book)).isEqualTo(10);
    }

    @Test
    void aRazorpaySaleAgainstAnUnknownOrderSellsNothing() {
        SiteBook book = saveBook("rzp-unknown", 100, true, 10, true);
        SiteCounterSaleRequest req = sale("RAZORPAY", item(book.getId(), 1));
        req.setGatewayOrderId("order_does_not_exist");
        req.setGatewayPaymentId("pay_x");
        req.setGatewaySignature("sig_x");
        assertThatThrownBy(() -> service.create(CLERK, req))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Unknown Razorpay order");
        assertThat(stockOf(book)).isEqualTo(10);
    }

    /**
     * Cart-tampering / amount-integrity: the QR was generated for one copy (₹100), but the sale is rung up
     * for two (₹200). The paid amount no longer matches the priced cart, so the sale is refused and NO stock
     * leaves the shelf — the shop never ships ₹200 of books against a ₹100 payment.
     */
    @Test
    void aRazorpaySaleWhoseCartGrewAfterCheckoutIsRejectedAndSellsNothing() {
        SiteBook book = saveBook("rzp-tamper", 100, true, 10, true);

        // Open a gateway order for ONE copy (amount priced server-side at ₹100).
        SiteCounterRazorpayOrderDto order = service.openRazorpayOrder(sale(null, item(book.getId(), 1)));

        // Now try to record a sale for TWO copies against that same ₹100 order.
        SiteCounterSaleRequest req = sale("RAZORPAY", item(book.getId(), 2));
        req.setGatewayOrderId(order.getGatewayOrderId());
        req.setGatewayPaymentId("pay_tampered");
        req.setGatewaySignature("sig_tampered");

        var ex = catchThrowableOfType(() -> service.create(CLERK, req), ResponseStatusException.class);
        assertThat(ex).isNotNull();
        assertThat(ex.getStatusCode().value()).isEqualTo(409);
        assertThat(stockOf(book)).isEqualTo(10);               // nothing sold
    }

    // ── Helpers ──

    private SiteCounterSaleRequest sale(String method, SiteCounterSaleItemInput... items) {
        SiteCounterSaleRequest r = new SiteCounterSaleRequest();
        r.setItems(new ArrayList<>(Arrays.asList(items)));
        r.setPaymentMethod(method);
        return r;
    }

    private SiteCounterSaleItemInput item(Long bookId, int qty) {
        return new SiteCounterSaleItemInput(bookId, qty);
    }

    private SiteBook saveBook(String slug, int priceRupees, boolean tracked, Integer stock, boolean active) {
        Instant now = Instant.now();
        return repository.save(SiteBook.builder()
                .slug(slug + "-" + System.nanoTime())
                .title("Title " + slug).author("Author")
                .genre(SiteBookGenre.LITERARY_FICTION).format(SiteBookFormat.PAPERBACK)
                .priceRupees(priceRupees).mrpRupees(priceRupees)
                .shelfStatus(SiteShelfStatus.ON_SHELF).active(active)
                .stockTracked(tracked).stockOnHand(stock).lowStockThreshold(2)
                .createdAt(now).updatedAt(now)
                .build());
    }

    private int stockOf(SiteBook b) {
        Integer s = repository.currentStock(b.getId());
        return s == null ? 0 : s;
    }
}
