package com.webappfoundation.site.purchasing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SiteInvoiceRegistryRepository extends JpaRepository<SiteInvoiceRegistryEntry, Long> {

    List<SiteInvoiceRegistryEntry> findByInvoiceKey(String invoiceKey);

    List<SiteInvoiceRegistryEntry> findByInvoiceKeyAndStatus(String invoiceKey, SiteInvoiceRegistryStatus status);

    Optional<SiteInvoiceRegistryEntry> findFirstByPurchaseInvoiceId(Long purchaseInvoiceId);

    List<SiteInvoiceRegistryEntry> findByPurchaseInvoiceIdIn(Collection<Long> purchaseInvoiceIds);

    List<SiteInvoiceRegistryEntry> findAllByOrderByScannedAtDesc();
}
