package com.webappfoundation.site.requests;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SiteRequestItemRepository extends JpaRepository<SiteRequestItem, Long> {
    Optional<SiteRequestItem> findBySlug(String slug);

    boolean existsBySlug(String slug);

    Optional<SiteRequestItem> findFirstByRequestTypeAndActiveTrue(SiteRequestType requestType);

    List<SiteRequestItem> findByIdIn(Collection<Long> ids);

    List<SiteRequestItem> findByActiveTrue();
}
