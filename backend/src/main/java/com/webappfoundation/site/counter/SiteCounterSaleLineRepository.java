package com.webappfoundation.site.counter;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SiteCounterSaleLineRepository extends JpaRepository<SiteCounterSaleLine, Long> {

    List<SiteCounterSaleLine> findBySaleIdOrderByIdAsc(Long saleId);

    List<SiteCounterSaleLine> findBySaleIdIn(Collection<Long> saleIds);
}
