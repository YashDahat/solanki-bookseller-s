package com.webappfoundation.site.books;

import com.webappfoundation.inventory.InventoryProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Stock for itemType BOOK, called by the fenced InventoryService from OrderService (place → reserve,
 * capture → commit, cancel/expiry → release). Untracked books are unlimited (no-op). Reserve is one atomic
 * conditional decrement of {@code stockOnHand}, so held copies leave the shelf count immediately; commit is a
 * no-op; release gives the copies back.
 */
@Component
public class SiteBookInventoryProvider implements InventoryProvider {

    private final SiteBookRepository repository;

    public SiteBookInventoryProvider(SiteBookRepository repository) {
        this.repository = repository;
    }

    @Override
    public String itemType() {
        return SiteBookCatalogResolver.ITEM_TYPE;
    }

    @Override
    public boolean availableAt(Long itemId, Long branchId) {
        return repository.findById(itemId).map(SiteBook::isActive).orElse(false);
    }

    @Override
    @Transactional
    public void reserve(Long itemId, String variantKey, Long branchId, int qty) {
        if (qty <= 0) return;
        SiteBook b = repository.findById(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Item no longer available"));
        if (!b.trackedStock()) return;
        if (repository.decrementIfAvailable(itemId, qty) == 0) {
            Integer left = repository.currentStock(itemId);
            int n = left == null ? 0 : Math.max(left, 0);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    n == 0 ? b.getTitle() + " is out of stock" : "Only " + n + " left of " + b.getTitle());
        }
    }

    @Override
    public void commit(Long itemId, String variantKey, Long branchId, int qty) {
        // No-op: the reservation already took the copies off the count.
    }

    @Override
    @Transactional
    public void release(Long itemId, String variantKey, Long branchId, int qty) {
        if (qty <= 0) return;
        repository.increment(itemId, qty);
    }
}
