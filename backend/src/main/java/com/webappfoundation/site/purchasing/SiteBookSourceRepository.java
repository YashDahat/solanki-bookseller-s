package com.webappfoundation.site.purchasing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SiteBookSourceRepository extends JpaRepository<SiteBookSource, Long> {

    List<SiteBookSource> findByBookId(Long bookId);

    List<SiteBookSource> findByBookIdIn(Collection<Long> bookIds);

    Optional<SiteBookSource> findFirstByBookIdAndSourceKey(Long bookId, String sourceKey);

    List<SiteBookSource> findBySupplierId(Long supplierId);

    List<SiteBookSource> findByPreferredTrue();

    boolean existsByBookId(Long bookId);
}
