package com.webappfoundation.site.engagement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SiteFavouriteRepository extends JpaRepository<SiteFavourite, Long> {
    List<SiteFavourite> findByUserIdOrderByCreatedAtDesc(Integer userId);

    Optional<SiteFavourite> findByUserIdAndBookId(Integer userId, Long bookId);

    List<SiteFavourite> findByBookId(Long bookId);
}
