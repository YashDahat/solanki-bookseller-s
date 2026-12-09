package com.webappfoundation.site.purchasing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SiteRestockOrderRepository extends JpaRepository<SiteRestockOrder, Long> {

    List<SiteRestockOrder> findByStatusInOrderByGeneratedAtDesc(Collection<SiteRestockOrderStatus> statuses);

    List<SiteRestockOrder> findByStatus(SiteRestockOrderStatus status);

    long countByStatus(SiteRestockOrderStatus status);

    List<SiteRestockOrder> findTop20ByStatusInOrderByGeneratedAtDesc(Collection<SiteRestockOrderStatus> statuses);
}
