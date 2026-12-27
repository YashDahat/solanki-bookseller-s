package com.webappfoundation.site.purchasing;

import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookFormat;
import com.webappfoundation.site.books.SiteBookGenre;
import com.webappfoundation.site.books.SiteBookRepository;
import com.webappfoundation.site.books.SiteBookService;
import com.webappfoundation.site.books.SiteBookUpsertRequest;
import com.webappfoundation.site.books.SiteShelfStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Adversarial tests for the distributor-bill intake desk (the "upload a bill → seed the catalogue" flow, which never adds stock), driving
 * the real scenarios: a back-dated (previous-month) bill, a future-dated bill, bad quantities, a bill with
 * no usable ISBN, re-committing a bill that was already posted, and — the sharp one — uploading LAST
 * MONTH'S bill a second time.
 *
 * <p>Books are pre-created in the catalogue so {@code commit} takes the "match existing book" branch and
 * never reaches the network metadata lookup. Valid ISBN-13 9780306406157 is used throughout.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SitePurchaseInvoiceHardeningTest {

    private static final Integer USER = 900001;
    private static final String ISBN = "9780306406157";

    @Autowired SitePurchaseInvoiceService service;
    @Autowired SiteBookService bookService;
    @Autowired SiteBookRepository bookRepository;

    // ── Bill dates ──

    @Test
    void aFutureDatedBillIsRejected() {
        SitePurchaseInvoiceRequest req = billFor(ISBN, 5, "INV-FUT");
        req.setBillDate(LocalDate.now().plusDays(5).toString());
        assertThatThrownBy(() -> service.create(USER, req))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("future");
    }

    @Test
    void aPreviousMonthBillIsAcceptedAsADraft() {
        // Entering an old paper bill is legitimate — back-dating must be allowed.
        LocalDate lastMonth = LocalDate.now().minusMonths(1);
        SitePurchaseInvoiceRequest req = billFor(ISBN, 5, "INV-OLD");
        req.setBillDate(lastMonth.toString());
        SitePurchaseInvoiceDto draft = service.create(USER, req);
        assertThat(draft.getBillDate()).isEqualTo(lastMonth);
        assertThat(draft.getStatus()).isEqualTo(SitePurchaseInvoiceStatus.DRAFT);
    }

    // ── Quantities & ISBNs ──

    @Test
    void draftRejectsQuantityOverTheCap() {
        SitePurchaseInvoiceRequest req = billFor(ISBN, 9_999, "INV-QTY"); // MAX_QTY is 500
        assertThatThrownBy(() -> service.create(USER, req))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("quantity must be 1-500");
    }

    @Test
    void draftRejectsZeroAndNegativeQuantity() {
        assertThatThrownBy(() -> service.create(USER, billFor(ISBN, 0, "INV-Q0")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("quantity must be 1-500");
        assertThatThrownBy(() -> service.create(USER, billFor(ISBN, -3, "INV-QN")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("quantity must be 1-500");
    }

    @Test
    void committingALineWithNoValidIsbnIsRejected() {
        // A line with just a title is allowed as a DRAFT, but commit demands a real ISBN.
        SitePurchaseInvoiceLineInput line = new SitePurchaseInvoiceLineInput();
        line.setTitle("Mystery book, no barcode");
        line.setQuantity(2);
        line.setMrpRupees(300);
        SitePurchaseInvoiceRequest req = new SitePurchaseInvoiceRequest();
        req.setSourceType("TEXT");
        req.setLines(List.of(line));
        SitePurchaseInvoiceDto draft = service.create(USER, req);

        assertThatThrownBy(() -> service.commit(draft.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("needs a valid ISBN");
    }

    // ── Commit lifecycle ──

    @Test
    void committingAnAlreadyCommittedBillIsRejected() {
        SiteBook book = catalogueBook("recommit", ISBN, 10);
        SitePurchaseInvoiceDto draft = service.create(USER, billFor(ISBN, 5, "INV-ONCE"));
        service.commit(draft.getId());

        assertThatThrownBy(() -> service.commit(draft.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already committed");
        assertThat(stockOf(book)).isEqualTo(10); // bills never add copies
    }

    @Test
    void committingABillLeavesTheExistingBooksStockUnchanged() {
        SiteBook book = catalogueBook("add", ISBN, 10);
        SitePurchaseInvoiceDto draft = service.create(USER, billFor(ISBN, 7, "INV-ADD"));
        service.commit(draft.getId());
        assertThat(stockOf(book)).isEqualTo(10); // only a shelf count or a manual scan changes stock
    }

    /**
     * Re-uploading last month's bill (same bill number, same lines): the second copy may be drafted, but the
     * duplicate guard refuses to commit it, and the shelf count never moves.
     */
    @Test
    void committingTheSameBillTwiceIsRejectedAsADuplicate() {
        SiteBook book = catalogueBook("dup-bill", ISBN, 10);

        SitePurchaseInvoiceDto first = service.create(USER, billFor(ISBN, 5, "IBD-2024-0917"));
        service.commit(first.getId());

        // Same bill number, same line — e.g. the clerk isn't sure if last month's bill was entered.
        SitePurchaseInvoiceDto second = service.create(USER, billFor(ISBN, 5, "IBD-2024-0917"));
        assertThatThrownBy(() -> service.commit(second.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Duplicate Invoice Detected");
        assertThat(stockOf(book)).isEqualTo(10);
    }

    // ── Helpers ──

    private SitePurchaseInvoiceRequest billFor(String isbn, int qty, String billNumber) {
        SitePurchaseInvoiceLineInput line = new SitePurchaseInvoiceLineInput();
        line.setIsbn(isbn);
        line.setTitle("Title " + billNumber);
        line.setAuthor("Author");
        line.setQuantity(qty);
        line.setMrpRupees(300);
        SitePurchaseInvoiceRequest req = new SitePurchaseInvoiceRequest();
        req.setSourceType("TEXT");
        req.setBillNumber(billNumber);
        req.setLines(List.of(line));
        return req;
    }

    private SiteBook catalogueBook(String slug, String isbn, int stock) {
        SiteBookUpsertRequest r = new SiteBookUpsertRequest();
        r.setTitle("Catalogue " + slug);
        r.setAuthor("Author");
        r.setIsbn13(isbn);
        r.setGenre(SiteBookGenre.LITERARY_FICTION);
        r.setFormat(SiteBookFormat.PAPERBACK);
        r.setPriceRupees(200);
        r.setMrpRupees(300);
        r.setShelfStatus(SiteShelfStatus.ON_SHELF);
        r.setSlug(slug);
        r.setStockTracked(true);
        r.setStockOnHand(stock);
        Long id = bookService.create(r).getId();
        return bookRepository.findById(id).orElseThrow();
    }

    private int stockOf(SiteBook b) {
        return bookRepository.findById(b.getId()).orElseThrow().stockCount();
    }
}
