package com.webappfoundation.site.counter;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface SiteCounterSaleRepository extends JpaRepository<SiteCounterSale, Long> {

    List<SiteCounterSale> findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(Instant from, Instant to);

    long countBySaleNumberStartingWith(String prefix);

    boolean existsBySaleNumber(String saleNumber);

    boolean existsByGatewayOrderId(String gatewayOrderId);
}
