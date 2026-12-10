package com.webappfoundation.site.purchasing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Closing-time restock run: every day at 9:00 PM shop time, rebuild the draft purchase orders for review. */
@Component
public class SiteRestockNightlyJob {

    private static final Logger log = LoggerFactory.getLogger(SiteRestockNightlyJob.class);

    private final SiteRestockService restockService;

    public SiteRestockNightlyJob(SiteRestockService restockService) {
        this.restockService = restockService;
    }

    @Scheduled(cron = "${site.restock.cron:0 0 21 * * *}", zone = "Asia/Kolkata")
    public void closingRun() {
        try {
            int orders = restockService.generate("NIGHTLY").size();
            log.info("[restock] closing run built {} draft purchase orders", orders);
        } catch (RuntimeException e) {
            log.warn("[restock] closing run failed: {}", e.getMessage());
        }
    }
}
