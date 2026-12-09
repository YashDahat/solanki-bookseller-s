package com.webappfoundation.site.requests;

import com.webappfoundation.catalog.CatalogItemResolver;
import com.webappfoundation.dto.CatalogItemDto;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** The ₹0 REQUEST sellable (Ask Anand). Not cart-able: submitted via POST /api/v1/reader-requests. */
@Component
public class SiteRequestCatalogResolver implements CatalogItemResolver {

    public static final String ITEM_TYPE = "REQUEST";

    private final SiteRequestItemRepository repository;

    public SiteRequestCatalogResolver(SiteRequestItemRepository repository) {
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
                .filter(SiteRequestItem::isActive)
                .map(i -> CatalogItemDto.builder()
                        .itemType(ITEM_TYPE)
                        .itemId(i.getId())
                        .name(i.getName())
                        .description(i.getDescription())
                        .price(BigDecimal.ZERO)
                        .slug(i.getSlug())
                        .detailPath("/ask-anand")
                        .category(i.getRequestType().name())
                        .active(true)
                        .cartable(false)
                        .workflowCode(i.getWorkflowCode())
                        .attributes(Map.of("requestType", i.getRequestType().name()))
                        .build())
                .toList();
    }
}
