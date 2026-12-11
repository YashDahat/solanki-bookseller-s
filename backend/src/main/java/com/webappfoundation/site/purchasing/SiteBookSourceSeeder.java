package com.webappfoundation.site.purchasing;

import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Builds the ISBN publisher/distributor directory for a site that existed before it:
 * 1. First run only (directory empty): replays every committed bill line into the directory.
 * 2. Every run: a book linked to a supplier but with no source yet gets one for that supplier, as preferred.
 * 3. First run only, demo suppliers present: a few demo books get a second, non-preferred demo source so the
 *    multi-publisher badges and the restock supplier switch have something to show. Flagged demo.
 * Idempotent; runs after the supplier seeder (@Order 40).
 */
@Component
@Order(45)
public class SiteBookSourceSeeder {

    private static final Logger log = LoggerFactory.getLogger(SiteBookSourceSeeder.class);
    private static final int DEMO_ALTERNATES = 6;

    private final SiteBookSourceRepository repository;
    private final SiteBookSourceService service;
    private final SiteBookSupplierRepository linkRepository;
    private final SiteSupplierRepository supplierRepository;
    private final SitePurchaseInvoiceRepository invoiceRepository;
    private final SitePurchaseInvoiceLineRepository lineRepository;
    private final SiteBookRepository bookRepository;

    public SiteBookSourceSeeder(SiteBookSourceRepository repository, SiteBookSourceService service,
                                SiteBookSupplierRepository linkRepository, SiteSupplierRepository supplierRepository,
                                SitePurchaseInvoiceRepository invoiceRepository,
                                SitePurchaseInvoiceLineRepository lineRepository, SiteBookRepository bookRepository) {
        this.repository = repository;
        this.service = service;
        this.linkRepository = linkRepository;
        this.supplierRepository = supplierRepository;
        this.invoiceRepository = invoiceRepository;
        this.lineRepository = lineRepository;
        this.bookRepository = bookRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seed() {
        boolean firstRun = repository.count() == 0;
        int replayed = 0;
        if (firstRun) {
            List<SitePurchaseInvoice> committed = invoiceRepository.findAll().stream()
                    .filter(i -> i.getStatus() == SitePurchaseInvoiceStatus.COMMITTED)
                    .sorted((a, b) -> {
                        LocalDate da = a.getBillDate(), db = b.getBillDate();
                        if (da == null || db == null) return 0;
                        return da.compareTo(db);
                    })
                    .toList();
            if (!committed.isEmpty()) {
                Map<Long, List<SitePurchaseInvoiceLine>> lines = lineRepository
                        .findByInvoiceIdIn(committed.stream().map(SitePurchaseInvoice::getId).toList()).stream()
                        .collect(Collectors.groupingBy(SitePurchaseInvoiceLine::getInvoiceId));
                for (SitePurchaseInvoice inv : committed) {
                    for (SitePurchaseInvoiceLine l : lines.getOrDefault(inv.getId(), List.of())) {
                        if (l.getBookId() == null || bookRepository.findById(l.getBookId()).isEmpty()) continue;
                        if (service.recordFromInvoice(l.getBookId(), l.getIsbn13(), inv, l) != null) replayed++;
                    }
                }
            }
        }

        int linked = 0;
        for (SiteBookSupplier link : linkRepository.findAll()) {
            if (repository.existsByBookId(link.getBookId())) continue;
            if (bookRepository.findById(link.getBookId()).isEmpty()) continue;
            if (supplierRepository.findById(link.getSupplierId()).isEmpty()) continue;
            service.ensureForSupplier(link.getBookId(), link.getSupplierId(), true);
            linked++;
        }

        int demo = firstRun ? seedDemoAlternates() : 0;
        if (replayed + linked + demo > 0) {
            log.info("[seed] book sources: {} from past bills, {} from supplier links, {} demo alternates", replayed, linked, demo);
        }
    }

    private int seedDemoAlternates() {
        List<SiteSupplier> demoSuppliers = supplierRepository.findAllByOrderBySupplierNameAsc().stream()
                .filter(SiteSupplier::isDemo).toList();
        if (demoSuppliers.size() < 2) return 0;
        int added = 0;
        Instant now = Instant.now();
        for (SiteBook b : bookRepository.findByDemoTrue()) {
            if (added >= DEMO_ALTERNATES) break;
            if (!b.trackedStock() || b.getIsbn13() == null) continue;
            List<SiteBookSource> existing = repository.findByBookId(b.getId());
            if (existing.size() != 1) continue;
            SiteBookSource main = existing.get(0);
            SiteSupplier alt = demoSuppliers.stream()
                    .filter(s -> !s.getId().equals(main.getSupplierId())).findFirst().orElse(null);
            if (alt == null) continue;
            if (main.getPublisherName() == null) {
                main.setPublisherName("Penguin Random House India (demo)");
                main.setLastInvoiceDate(LocalDate.now().minusDays(12));
                main.setLastUnitRate(rate(b, 0.62));
                main.setLastDiscountPercent(BigDecimal.valueOf(38).setScale(2, RoundingMode.HALF_UP));
                main.setDemo(true);
                main.setSourceKey(SiteBookSourceService.key(main.getSupplierId(), main.getDistributorName(), main.getPublisherName()));
                main.setUpdatedAt(now);
                repository.save(main);
            }
            String publisher = "Westland Books (demo)";
            repository.save(SiteBookSource.builder()
                    .bookId(b.getId()).isbn13(b.getIsbn13()).supplierId(alt.getId())
                    .distributorName(alt.getSupplierName()).publisherName(publisher)
                    .sourceKey(SiteBookSourceService.key(alt.getId(), alt.getSupplierName(), publisher))
                    .lastInvoiceDate(LocalDate.now().minusDays(40)).lastUnitRate(rate(b, 0.67))
                    .lastDiscountPercent(BigDecimal.valueOf(33).setScale(2, RoundingMode.HALF_UP))
                    .lastMrpRupees(b.getMrpRupees()).billCount(1).copiesBought(3)
                    .preferred(false).demo(true).createdAt(now).updatedAt(now)
                    .build());
            added++;
        }
        return added;
    }

    private static BigDecimal rate(SiteBook b, double share) {
        int mrp = b.getMrpRupees() == null ? 0 : b.getMrpRupees();
        return BigDecimal.valueOf(mrp * share).setScale(2, RoundingMode.HALF_UP);
    }
}
