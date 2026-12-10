package com.webappfoundation.site.purchasing;

import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookGenre;
import com.webappfoundation.site.books.SiteBookRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Demo distributors (one in Camp, one at Appa Balwant Chowk) so the restock hub has something to group by.
 * Idempotent: only runs when there are no suppliers at all, and only links books that have no supplier yet.
 * Both rows are flagged demo — replace the names and add real WhatsApp numbers before launch.
 */
@Component
@Order(40)
public class SiteSupplierSeeder {

    private static final Logger log = LoggerFactory.getLogger(SiteSupplierSeeder.class);

    private final SiteSupplierRepository supplierRepository;
    private final SiteBookSupplierRepository linkRepository;
    private final SiteBookRepository bookRepository;

    public SiteSupplierSeeder(SiteSupplierRepository supplierRepository, SiteBookSupplierRepository linkRepository,
                              SiteBookRepository bookRepository) {
        this.supplierRepository = supplierRepository;
        this.linkRepository = linkRepository;
        this.bookRepository = bookRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seed() {
        if (supplierRepository.count() > 0) return;
        Instant now = Instant.now();
        SiteSupplier camp = supplierRepository.save(SiteSupplier.builder()
                .supplierName("Camp Book Distributors (demo)").marketArea("Camp")
                .supplierNotes("Demo supplier: English trade paperbacks, bestsellers, manga. Replace with the real distributor.")
                .active(true).demo(true).createdAt(now).updatedAt(now).build());
        SiteSupplier abc = supplierRepository.save(SiteSupplier.builder()
                .supplierName("Appa Balwant Chowk Wholesale (demo)").marketArea("Appa Balwant Chowk")
                .supplierNotes("Demo supplier: Marathi titles and children's books. Replace with the real distributor.")
                .active(true).demo(true).createdAt(now).updatedAt(now).build());
        int linked = 0;
        for (SiteBook b : bookRepository.findAll()) {
            if (linkRepository.findFirstByBookId(b.getId()).isPresent()) continue;
            boolean chowk = b.getGenre() == SiteBookGenre.MARATHI || b.getGenre() == SiteBookGenre.CHILDRENS;
            linkRepository.save(SiteBookSupplier.builder().bookId(b.getId())
                    .supplierId(chowk ? abc.getId() : camp.getId()).build());
            linked++;
        }
        log.info("[seed] demo suppliers created, {} books linked", linked);
    }
}
