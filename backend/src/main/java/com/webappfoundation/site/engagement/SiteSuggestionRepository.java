package com.webappfoundation.site.engagement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SiteSuggestionRepository extends JpaRepository<SiteSuggestion, Long> {
    List<SiteSuggestion> findAllByOrderByCreatedAtDesc();

    List<SiteSuggestion> findByUserIdOrderByCreatedAtDesc(Integer userId);

    List<SiteSuggestion> findByStatusOrderByUpdatedAtDesc(SiteSuggestionStatus status);
}
