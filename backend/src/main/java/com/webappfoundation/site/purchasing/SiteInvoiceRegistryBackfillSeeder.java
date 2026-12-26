package com.webappfoundation.site.purchasing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Registers bills taken in before the registry existed: every COMMITTED bill with a bill number becomes PROCESSED,
 * every open DRAFT with one becomes STAGED (or FLAGGED). Idempotent: bills that already have a row are left alone.
 */
@Component
@Order(60)
public class SiteInvoiceRegistryBackfillSeeder {

    private static final Logger log = LoggerFactory.getLogger(SiteInvoiceRegistryBackfillSeeder.class);

    private final SitePurchaseInvoiceRepository invoiceRepository;
    private final SitePurchaseInvoiceLineRepository lineRepository;
    private final SiteInvoiceRegistryService registryService;

    public SiteInvoiceRegistryBackfillSeeder(SitePurchaseInvoiceRepository invoiceRepository,
                                             SitePurchaseInvoiceLineRepository lineRepository,
                                             SiteInvoiceRegistryService registryService) {
        this.invoiceRepository = invoiceRepository;
        this.lineRepository = lineRepository;
        this.registryService = registryService;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void backfill() {
        List<SitePurchaseInvoice> all = invoiceRepository.findAllByOrderByCreatedAtDesc();
        if (all.isEmpty()) return;
        Map<Long, SiteInvoiceRegistryEntry> existing =
                registryService.byPurchaseInvoice(all.stream().map(SitePurchaseInvoice::getId).toList());
        int processed = 0;
        int staged = 0;
        // Oldest first, so the earliest commit of a bill is the original.
        for (int i = all.size() - 1; i >= 0; i--) {
            SitePurchaseInvoice inv = all.get(i);
            if (existing.containsKey(inv.getId()) || SiteInvoiceRegistryService.invoiceKey(inv.getBillNumber()) == null) continue;
            if (inv.getStatus() == SitePurchaseInvoiceStatus.COMMITTED) {
                registryService.markProcessed(inv, lineRepository.findByInvoiceIdOrderByLineNoAsc(inv.getId()));
                processed++;
            }
        }
        for (SitePurchaseInvoice inv : all) {
            if (existing.containsKey(inv.getId()) || inv.getStatus() != SitePurchaseInvoiceStatus.DRAFT
                    || SiteInvoiceRegistryService.invoiceKey(inv.getBillNumber()) == null) continue;
            registryService.stage(inv, lineRepository.findByInvoiceIdOrderByLineNoAsc(inv.getId()));
            staged++;
        }
        if (processed + staged > 0) log.info("[seed] invoice registry backfilled: {} processed, {} open drafts", processed, staged);
    }
}
