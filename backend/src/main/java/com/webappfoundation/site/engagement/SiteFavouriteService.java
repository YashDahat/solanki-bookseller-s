package com.webappfoundation.site.engagement;

import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.model.LoyaltyEventType;
import com.webappfoundation.service.LoyaltyEventService;
import com.webappfoundation.site.books.SiteBookCatalogResolver;
import com.webappfoundation.site.books.SiteBookDto;
import com.webappfoundation.site.books.SiteBookService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Per-user favourite books. Saving one sends the consent-gated WISHLIST loyalty beacon. */
@Service
public class SiteFavouriteService {

    private final SiteFavouriteRepository repository;
    private final SiteBookService bookService;
    private final LoyaltyEventService loyaltyEventService;

    public SiteFavouriteService(SiteFavouriteRepository repository, SiteBookService bookService,
                                LoyaltyEventService loyaltyEventService) {
        this.repository = repository;
        this.bookService = bookService;
        this.loyaltyEventService = loyaltyEventService;
    }

    public List<SiteBookDto> list(Integer userId) {
        List<SiteFavourite> favs = repository.findByUserIdOrderByCreatedAtDesc(userId);
        Map<Long, SiteBookDto> books = bookService.byIds(favs.stream().map(SiteFavourite::getBookId).toList());
        List<SiteBookDto> out = new ArrayList<>();
        for (SiteFavourite f : favs) {
            SiteBookDto b = books.get(f.getBookId());
            if (b != null && b.isActive()) out.add(b);
        }
        return out;
    }

    public List<Long> ids(Integer userId) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(SiteFavourite::getBookId).toList();
    }

    @Transactional
    public void add(Integer userId, Long bookId) {
        if (!bookService.exists(bookId)) throw new ResourceNotFoundException("Book not found: " + bookId);
        if (repository.findByUserIdAndBookId(userId, bookId).isPresent()) return;
        repository.save(SiteFavourite.builder().userId(userId).bookId(bookId).createdAt(Instant.now()).build());
        loyaltyEventService.recordActivity(userId, LoyaltyEventType.WISHLIST, SiteBookCatalogResolver.ITEM_TYPE, bookId);
    }

    @Transactional
    public void remove(Integer userId, Long bookId) {
        repository.findByUserIdAndBookId(userId, bookId).ifPresent(repository::delete);
    }
}
