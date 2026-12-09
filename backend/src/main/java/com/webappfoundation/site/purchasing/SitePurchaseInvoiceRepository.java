package com.webappfoundation.site.purchasing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SitePurchaseInvoiceRepository extends JpaRepository<SitePurchaseInvoice, Long> {

    List<SitePurchaseInvoice> findAllByOrderByCreatedAtDesc();

    long countByStatus(SitePurchaseInvoiceStatus status);
}
