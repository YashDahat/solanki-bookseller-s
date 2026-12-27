package com.webappfoundation.site.purchasing;

import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Live status strip for the unified Products desk (ADMIN via /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/products-desk")
public class SiteAdminProductsDeskController {

    private final SiteBookRepository bookRepository;
    private final SitePurchaseInvoiceService invoiceService;
    private final SiteRestockService restockService;

    public SiteAdminProductsDeskController(SiteBookRepository bookRepository, SitePurchaseInvoiceService invoiceService,
                                           SiteRestockService restockService) {
        this.bookRepository = bookRepository;
        this.invoiceService = invoiceService;
        this.restockService = restockService;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        List<SiteBook> active = bookRepository.findByActiveTrue();
        long tracked = active.stream().filter(SiteBook::trackedStock).count();
        long pendingAudit = active.stream().filter(SiteBook::awaitingAudit).count();
        // Seeded titles waiting for a shelf count are not real shortages, so they are counted separately.
        long out = active.stream().filter(b -> !b.awaitingAudit() && "OUT".equals(b.availability())).count();
        long low = active.stream().filter(b -> !b.awaitingAudit() && "LOW".equals(b.availability())).count();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("activeBooks", active.size());
        m.put("trackedBooks", tracked);
        m.put("lowStock", low);
        m.put("outOfStock", out);
        m.put("pendingAudit", pendingAudit);
        m.put("pendingInvoices", invoiceService.draftCount());
        m.put("restockDrafts", restockService.count(SiteRestockOrderStatus.DRAFT));
        m.put("restockApproved", restockService.count(SiteRestockOrderStatus.APPROVED));
        m.put("nextRestockRun", restockService.nextRun().toOffsetDateTime().toString());
        m.put("reviewWhatsappUrl", restockService.reviewWhatsappUrl());
        return m;
    }
}
