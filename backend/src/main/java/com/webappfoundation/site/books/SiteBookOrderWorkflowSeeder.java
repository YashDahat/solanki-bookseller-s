package com.webappfoundation.site.books;

import com.webappfoundation.connector.builtin.EmailConnector;
import com.webappfoundation.connector.demo.DemoRefundConnector;
import com.webappfoundation.dto.WorkflowDto;
import com.webappfoundation.model.RefundPolicy;
import com.webappfoundation.service.WorkflowService;
import com.webappfoundation.site.common.SiteEmailConnector;
import com.webappfoundation.site.common.SiteShopSettingService;
import com.webappfoundation.site.common.SiteValidation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Defines the {@code book_order} workflow (the site default) and seeds the demo shelf. Idempotent:
 * defineWorkflow no-ops when the code exists; books are inserted only when their slug is missing.
 */
@Component
@Order(10)
public class SiteBookOrderWorkflowSeeder {

    private static final Logger log = LoggerFactory.getLogger(SiteBookOrderWorkflowSeeder.class);
    public static final String CODE = "book_order";

    private final WorkflowService workflowService;
    private final SiteBookRepository bookRepository;
    private final SiteShopSettingService settingService;

    public SiteBookOrderWorkflowSeeder(WorkflowService workflowService, SiteBookRepository bookRepository,
                                       SiteShopSettingService settingService) {
        this.workflowService = workflowService;
        this.bookRepository = bookRepository;
        this.settingService = settingService;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(10)
    public void seed() {
        try {
            defineWorkflow();
        } catch (Exception e) {
            log.error("book_order workflow seeding failed: {}", e.getMessage());
        }
        try {
            settingService.get();
            seedBooks();
        } catch (Exception e) {
            log.error("Demo book seeding failed: {}", e.getMessage());
        }
    }

    private void defineWorkflow() {
        workflowService.defineWorkflow(WorkflowDto.builder()
                .code(CODE)
                .label("Book orders: collect at the stall or Pune delivery")
                .staffRole("Bookseller")
                .isDefault(true)
                .stages(List.of(
                        stage("PLACED", "Order placed", true, false, false, true, RefundPolicy.FULL, 100, 30, List.of()),
                        stage("PAID", "Payment received", false, true, false, true, RefundPolicy.FULL, 100, 120, List.of(
                                email("book.paid"),
                                binding(EmailConnector.ID, EmailConnector.EMAIL_STORE, Map.of()))),
                        stage("CONFIRMED", "Books set aside", false, false, false, true, RefundPolicy.FULL, 100, 2880, List.of(
                                email("book.confirmed"))),
                        stage("READY", "Ready for pickup / out for delivery", false, false, false, false, RefundPolicy.NONE, 0, 1440, List.of(
                                email("book.ready"))),
                        stage("COMPLETED", "Collected / delivered", false, false, true, false, RefundPolicy.NONE, 0, null, List.of(
                                email("book.completed"))),
                        stage("CANCELLED", "Cancelled", false, false, true, false, RefundPolicy.NONE, 0, null, List.of(
                                email("book.cancelled"),
                                binding(DemoRefundConnector.ID, DemoRefundConnector.REFUND_ISSUE, Map.of())))))
                .build());
    }

    private static WorkflowDto.StageDto stage(String code, String label, boolean initial, boolean onPaidEntry,
                                              boolean terminal, boolean cancellable, RefundPolicy policy,
                                              Integer refundPercent, Integer targetMinutes,
                                              List<WorkflowDto.BindingDto> bindings) {
        return WorkflowDto.StageDto.builder()
                .code(code).label(label)
                .initial(initial).onPaidEntry(onPaidEntry).terminal(terminal)
                .cancellable(cancellable).refundPolicy(policy).refundPercent(refundPercent)
                .targetMinutes(targetMinutes)
                .bindings(bindings)
                .build();
    }

    private static WorkflowDto.BindingDto binding(String connectorId, String actionCode, Map<String, String> params) {
        return WorkflowDto.BindingDto.builder()
                .connectorId(connectorId).actionCode(actionCode).enabled(true).params(params)
                .build();
    }

    private static WorkflowDto.BindingDto email(String template) {
        return binding(SiteEmailConnector.ID, SiteEmailConnector.NOTIFY_CUSTOMER, Map.of("template", template));
    }

    // ── Demo shelf (prices are demo data; demo=true) ──

    private void seedBooks() {
        List<SiteBook> demo = new ArrayList<>();
        demo.add(book("12 Years: My Messed-Up Love Story", "Chetan Bhagat", SiteBookGenre.BESTSELLERS, SiteBookFormat.PAPERBACK, SiteShelfStatus.ON_SHELF, 299, true, "Window display"));
        demo.add(book("Harry Potter Box Set", "J.K. Rowling", SiteBookGenre.BOX_SETS, SiteBookFormat.BOX_SET, SiteShelfStatus.ON_SHELF, 4999, true, "Front corridor rack"));
        demo.add(book("One Piece Vol. 1", "Eiichiro Oda", SiteBookGenre.GRAPHIC_NOVELS_MANGA, SiteBookFormat.PAPERBACK, SiteShelfStatus.ON_SHELF, 699, false, "Manga stack"));
        demo.add(book("Persepolis", "Marjane Satrapi", SiteBookGenre.GRAPHIC_NOVELS_MANGA, SiteBookFormat.PAPERBACK, SiteShelfStatus.CAN_SOURCE, 699, false, null));
        demo.add(book("The Complete Adventures of Tintin (box set)", "Hergé", SiteBookGenre.BOX_SETS, SiteBookFormat.BOX_SET, SiteShelfStatus.CAN_SOURCE, 9999, false, null));
        demo.add(book("The God of Small Things", "Arundhati Roy", SiteBookGenre.LITERARY_FICTION, SiteBookFormat.PAPERBACK, SiteShelfStatus.ON_SHELF, 499, false, "Front corridor rack"));
        demo.add(book("Atomic Habits", "James Clear", SiteBookGenre.SELF_HELP, SiteBookFormat.PAPERBACK, SiteShelfStatus.ON_SHELF, 799, true, "Window display"));
        demo.add(book("The Psychology of Money", "Morgan Housel", SiteBookGenre.SELF_HELP, SiteBookFormat.PAPERBACK, SiteShelfStatus.ON_SHELF, 399, false, null));
        demo.add(book("Wings of Fire", "A.P.J. Abdul Kalam", SiteBookGenre.NON_FICTION, SiteBookFormat.PAPERBACK, SiteShelfStatus.ON_SHELF, 399, false, null));
        demo.add(book("Shyamchi Aai", "Sane Guruji", SiteBookGenre.MARATHI, SiteBookFormat.PAPERBACK, SiteShelfStatus.CAN_SOURCE, 200, false, null));
        int added = 0;
        for (SiteBook b : demo) {
            if (!bookRepository.existsBySlug(b.getSlug())) {
                bookRepository.save(b);
                added++;
            }
        }
        if (added > 0) log.info("Seeded {} demo book(s)", added);
    }

    private static SiteBook book(String title, String author, SiteBookGenre genre, SiteBookFormat format,
                                 SiteShelfStatus status, int price, boolean featured, String location) {
        Instant now = Instant.now();
        return SiteBook.builder()
                .slug(SiteValidation.slugify(title))
                .title(title).author(author).genre(genre).format(format)
                .priceRupees(price).mrpRupees(price)
                .shelfStatus(status).shelfUpdatedAt(now).shelfLocation(location)
                .featured(featured).active(true).demo(true).workflowCode(CODE)
                .createdAt(now).updatedAt(now)
                .build();
    }
}
