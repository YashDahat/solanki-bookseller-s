package com.webappfoundation.site.counter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hibernate created site_counter_sale.payment_method with a CHECK constraint listing only CASH/UPI, and
 * ddl-auto=update never widens it. Dropping that generated constraint lets RAZORPAY sales be stored; the enum
 * mapping still limits what the app writes. Idempotent (IF EXISTS) and never blocks boot.
 */
@Component
@Order(5)
public class SiteCounterPaymentColumnUpgrader {

    private static final Logger log = LoggerFactory.getLogger(SiteCounterPaymentColumnUpgrader.class);

    private final JdbcTemplate jdbcTemplate;

    public SiteCounterPaymentColumnUpgrader(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void widenPaymentMethod() {
        try {
            jdbcTemplate.execute("ALTER TABLE IF EXISTS site_counter_sale DROP CONSTRAINT IF EXISTS site_counter_sale_payment_method_check");
        } catch (Exception e) {
            log.warn("[counter] could not widen payment_method check constraint: {}", e.getClass().getSimpleName());
        }
    }
}
