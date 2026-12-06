package com.webappfoundation.site.requests;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SiteReaderRequestRepository extends JpaRepository<SiteReaderRequest, Long> {
    Optional<SiteReaderRequest> findByOrderId(Long orderId);

    List<SiteReaderRequest> findByUserIdOrderByCreatedAtDesc(Integer userId);

    List<SiteReaderRequest> findAllByOrderByCreatedAtDesc();
}
