package com.webappfoundation.site.requests;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SiteRequestMessageRepository extends JpaRepository<SiteRequestMessage, Long> {
    List<SiteRequestMessage> findByRequestIdOrderByCreatedAtAsc(Long requestId);

    List<SiteRequestMessage> findByRequestIdInOrderByCreatedAtAsc(Collection<Long> requestIds);
}
