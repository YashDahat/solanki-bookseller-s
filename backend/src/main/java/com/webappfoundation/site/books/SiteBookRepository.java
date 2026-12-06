package com.webappfoundation.site.books;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SiteBookRepository extends JpaRepository<SiteBook, Long> {
    Optional<SiteBook> findBySlug(String slug);

    boolean existsBySlug(String slug);

    Optional<SiteBook> findFirstByIsbn13(String isbn13);

    List<SiteBook> findByActiveTrue();

    List<SiteBook> findByIdIn(Collection<Long> ids);

    List<SiteBook> findAllByOrderByTitleAsc();
}
