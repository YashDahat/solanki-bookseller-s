package com.webappfoundation.site.books;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    List<SiteBook> findByDemoTrue();

    /** Atomic conditional decrement for a tracked book; returns 0 when untracked or short of stock. */
    @Modifying(flushAutomatically = true)
    @Query("update SiteBook b set b.stockOnHand = b.stockOnHand - :qty "
            + "where b.id = :id and b.stockTracked = true and b.stockOnHand >= :qty")
    int decrementIfAvailable(@Param("id") Long id, @Param("qty") int qty);

    /** Gives copies back to a tracked book; returns 0 when untracked. */
    @Modifying(flushAutomatically = true)
    @Query("update SiteBook b set b.stockOnHand = coalesce(b.stockOnHand, 0) + :qty "
            + "where b.id = :id and b.stockTracked = true")
    int increment(@Param("id") Long id, @Param("qty") int qty);

    @Query("select b.stockOnHand from SiteBook b where b.id = :id")
    Integer currentStock(@Param("id") Long id);
}
