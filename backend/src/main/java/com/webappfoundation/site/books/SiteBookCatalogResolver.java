package com.webappfoundation.site.books;

import com.webappfoundation.catalog.CatalogItemResolver;
import com.webappfoundation.dto.CatalogItemDto;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The BOOK sellable. Only active, orderable books resolve: OUT_OF_PRINT and tracked books with no stock are
 * refused, so the order spine rejects them as "Item not available". Counts are held by SiteBookInventoryProvider.
 */
@Component
public class SiteBookCatalogResolver implements CatalogItemResolver {

    public static final String ITEM_TYPE = "BOOK";

    private final SiteBookRepository repository;

    public SiteBookCatalogResolver(SiteBookRepository repository) {
        this.repository = repository;
    }

    @Override
    public String itemType() {
        return ITEM_TYPE;
    }

    @Override
    public List<CatalogItemDto> resolve(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        return repository.findByIdIn(ids).stream()
                .filter(SiteBook::isActive)
                .filter(b -> b.getShelfStatus() != SiteShelfStatus.OUT_OF_PRINT)
                .filter(b -> !b.trackedStock() || b.stockCount() > 0)
                .map(this::toDto)
                .toList();
    }

    private CatalogItemDto toDto(SiteBook b) {
        Map<String, Object> attrs = new LinkedHashMap<>();
        attrs.put("author", b.getAuthor());
        attrs.put("shelfStatus", b.getShelfStatus().name());
        attrs.put("format", b.getFormat().name());
        attrs.put("mrpRupees", b.getMrpRupees());
        attrs.put("availability", b.availability());
        return CatalogItemDto.builder()
                .itemType(ITEM_TYPE)
                .itemId(b.getId())
                .name(b.getTitle())
                .description("by " + b.getAuthor())
                .price(BigDecimal.valueOf(b.getPriceRupees() == null ? 0 : b.getPriceRupees()))
                .imageUrl(b.getCoverImageUrl())
                .images(b.getCoverImageUrl() == null ? List.of() : List.of(b.getCoverImageUrl()))
                .slug(b.getSlug())
                .detailPath("/books/" + b.getSlug())
                .category(b.getGenre().name())
                .active(b.isActive())
                .cartable(true)
                .workflowCode(b.getWorkflowCode() == null ? "book_order" : b.getWorkflowCode())
                .attributes(attrs)
                .build();
    }
}
