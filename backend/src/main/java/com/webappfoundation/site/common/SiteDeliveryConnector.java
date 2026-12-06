package com.webappfoundation.site.common;

import com.webappfoundation.connector.CheckoutContext;
import com.webappfoundation.connector.ConnectorAction;
import com.webappfoundation.connector.ConnectorCategory;
import com.webappfoundation.connector.OrderItemSnapshot;
import com.webappfoundation.connector.QuoteConnector;
import com.webappfoundation.connector.QuoteOption;
import com.webappfoundation.service.ConnectorConfigService;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * Pune delivery fee as a checkout quote (SHIPPING, so the spine skips it for self-pickup). Priced from the
 * admin shop settings; offered only for carts made entirely of BOOK lines while delivery is enabled.
 * The chosen option becomes an {@code OrderAdjustment} (its own visible line on the order).
 */
@Component
public class SiteDeliveryConnector implements QuoteConnector {

    public static final String ID = "site.delivery";
    public static final String OPTION_PUNE = "pune";

    private final ConnectorConfigService configService;
    private final SiteShopSettingService settingService;

    public SiteDeliveryConnector(ConnectorConfigService configService, SiteShopSettingService settingService) {
        this.configService = configService;
        this.settingService = settingService;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Pune delivery (stall)";
    }

    @Override
    public ConnectorCategory category() {
        return ConnectorCategory.SHIPPING;
    }

    @Override
    public boolean enabled() {
        return configService.isEnabled(ID, true);
    }

    @Override
    public Set<ConnectorAction> actions() {
        return Set.of();
    }

    @Override
    public List<QuoteOption> quote(CheckoutContext ctx) {
        if (ctx == null || ctx.getItems() == null || ctx.getItems().isEmpty()) return List.of();
        for (OrderItemSnapshot i : ctx.getItems()) {
            if (!"BOOK".equals(i.getItemType())) return List.of();
        }
        SiteShopSetting s = settingService.get();
        if (!s.isDeliveryEnabled()) return List.of();
        int fee = Math.max(0, s.getDeliveryFeeRupees());
        return List.of(QuoteOption.builder()
                .connectorId(ID)
                .code(OPTION_PUNE)
                .label(fee > 0 ? "Pune delivery" : "Pune delivery (free)")
                .amount(BigDecimal.valueOf(fee))
                .detail("Delivered by the stall within Pune (PIN " + s.getDeliveryPinPrefix() + "xxx)")
                .build());
    }
}
