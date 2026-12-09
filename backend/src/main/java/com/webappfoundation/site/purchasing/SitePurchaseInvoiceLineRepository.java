package com.webappfoundation.site.purchasing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SitePurchaseInvoiceLineRepository extends JpaRepository<SitePurchaseInvoiceLine, Long> {

    List<SitePurchaseInvoiceLine> findByInvoiceIdOrderByLineNoAsc(Long invoiceId);

    List<SitePurchaseInvoiceLine> findByInvoiceIdIn(Collection<Long> invoiceIds);
}
