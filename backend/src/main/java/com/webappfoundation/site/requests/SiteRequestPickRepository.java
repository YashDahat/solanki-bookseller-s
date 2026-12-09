package com.webappfoundation.site.requests;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SiteRequestPickRepository extends JpaRepository<SiteRequestPick, Long> {
    List<SiteRequestPick> findByRequestIdOrderByPositionAsc(Long requestId);
}
