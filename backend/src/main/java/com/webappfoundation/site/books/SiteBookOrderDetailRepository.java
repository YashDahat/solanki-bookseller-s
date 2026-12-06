package com.webappfoundation.site.books;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SiteBookOrderDetailRepository extends JpaRepository<SiteBookOrderDetail, Long> {
    Optional<SiteBookOrderDetail> findByOrderId(Long orderId);

    List<SiteBookOrderDetail> findTop200ByOrderByCreatedAtDesc();
}
