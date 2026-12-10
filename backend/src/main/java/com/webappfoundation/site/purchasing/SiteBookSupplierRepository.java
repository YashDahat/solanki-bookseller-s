package com.webappfoundation.site.purchasing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SiteBookSupplierRepository extends JpaRepository<SiteBookSupplier, Long> {

    Optional<SiteBookSupplier> findFirstByBookId(Long bookId);

    List<SiteBookSupplier> findByBookIdIn(Collection<Long> bookIds);

    List<SiteBookSupplier> findBySupplierId(Long supplierId);
}
