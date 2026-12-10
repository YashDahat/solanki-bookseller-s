package com.webappfoundation.site.purchasing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SiteRestockOrderLineRepository extends JpaRepository<SiteRestockOrderLine, Long> {

    List<SiteRestockOrderLine> findByRestockOrderIdOrderByTitleSnapshotAsc(Long restockOrderId);

    List<SiteRestockOrderLine> findByRestockOrderIdIn(Collection<Long> restockOrderIds);
}
