package com.webappfoundation.site.purchasing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SiteSupplierRepository extends JpaRepository<SiteSupplier, Long> {

    List<SiteSupplier> findAllByOrderBySupplierNameAsc();

    Optional<SiteSupplier> findFirstBySupplierNameIgnoreCase(String supplierName);
}
