package com.webappfoundation.site.common;

import com.webappfoundation.dto.LoyaltyEventRuleDto;
import com.webappfoundation.model.LoyaltyEventType;
import com.webappfoundation.model.WorkflowStage;
import com.webappfoundation.repository.WorkflowRepository;
import com.webappfoundation.service.LoyaltyConfigService;
import com.webappfoundation.service.WorkflowService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Public read-only site info: shop facts + live hours, ways to earn coins, and a workflow's stage timeline. */
@RestController
@RequestMapping("/api/v1/public")
public class SiteShopInfoController {

    private final SiteShopSettingService settingService;
    private final LoyaltyConfigService loyaltyConfigService;
    private final WorkflowService workflowService;
    private final WorkflowRepository workflowRepository;

    public SiteShopInfoController(SiteShopSettingService settingService, LoyaltyConfigService loyaltyConfigService,
                                  WorkflowService workflowService, WorkflowRepository workflowRepository) {
        this.settingService = settingService;
        this.loyaltyConfigService = loyaltyConfigService;
        this.workflowService = workflowService;
        this.workflowRepository = workflowRepository;
    }

    @GetMapping("/shop-info")
    public Map<String, Object> shopInfo() {
        SiteShopSetting s = settingService.get();
        ZonedDateTime now = SiteShopHours.now();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", "Solanki Booksellers");
        m.put("legalName", "Solanki bookseller's");
        m.put("address", "4 Atul Chambers, Moledina Road, opposite SGS Mall, beside Dorabjee's, Camp, Pune 411001");
        m.put("latitude", 18.518951);
        m.put("longitude", 73.87712);
        m.put("phone", "+91 94225 15882");
        m.put("phoneHref", "tel:+919422515882");
        m.put("whatsapp", s.getWhatsappNumber());
        m.put("whatsappUrl", "https://wa.me/" + s.getWhatsappNumber());
        m.put("mapsUrl", "https://www.google.com/maps/place/?q=place_id:ChIJxZhKsAXBwjsRD3tPGVpDd5M");
        m.put("timezone", SiteShopHours.ZONE.getId());
        m.put("hours", SiteShopHours.week());
        m.put("isOpenNow", SiteShopHours.isOpen(now));
        m.put("closesAt", SiteShopHours.isOpen(now) ? SiteShopHours.close(now.getDayOfWeek()).toString() : null);
        m.put("nextOpening", SiteShopHours.nextOpening(now));
        m.put("rating", 4.2);
        m.put("reviewCount", 71);
        m.put("payments", List.of("GPay / UPI", "Cash"));
        m.put("deliveryEnabled", s.isDeliveryEnabled());
        m.put("deliveryFeeRupees", s.getDeliveryFeeRupees());
        m.put("deliveryPinPrefix", s.getDeliveryPinPrefix());
        m.put("replyByHour", s.getReplyByHour());
        return m;
    }

    /** Live earns-coins rules from the loyalty engine — never hard-coded numbers. */
    @GetMapping("/loyalty/ways-to-earn")
    public List<Map<String, Object>> waysToEarn() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (LoyaltyEventRuleDto r : loyaltyConfigService.listEventRules()) {
            if (!r.isEarnsCoins() || r.getEventType() == null || r.getEventType() == LoyaltyEventType.PURCHASE) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("eventType", r.getEventType().name());
            m.put("label", label(r.getEventType()));
            m.put("coins", r.getPoints() == null ? 0 : r.getPoints().intValue());
            m.put("perDayCap", r.getPerDayCap());
            m.put("onceOnly", r.isOnceOnly());
            out.add(m);
        }
        return out;
    }

    /** Ordered stages of a workflow, for the customer's progress timeline (labels + SLA + cancel policy). */
    @GetMapping("/workflows/{code}/stages")
    public List<Map<String, Object>> stages(@PathVariable String code) {
        if (!workflowRepository.existsByCode(code)) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (WorkflowStage s : workflowService.stages(code)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", s.getCode());
            m.put("label", s.getLabel());
            m.put("ordinal", s.getOrdinal());
            m.put("initial", s.isInitial());
            m.put("onPaidEntry", s.isOnPaidEntry());
            m.put("terminal", s.isTerminal());
            m.put("cancellable", s.isCancellable());
            m.put("refundPolicy", s.getRefundPolicy() == null ? null : s.getRefundPolicy().name());
            m.put("refundPercent", s.getRefundPercent());
            m.put("targetMinutes", s.getTargetMinutes());
            out.add(m);
        }
        return out;
    }

    private static String label(LoyaltyEventType t) {
        return switch (t) {
            case REVIEW -> "Rate a book you bought";
            case REVIEW_MEDIA -> "Add a photo to your review";
            case REFERRAL_SIGNUP -> "A friend joins with your link";
            case REFERRAL_PURCHASE -> "A friend you referred buys their first book";
            case FEEDBACK -> "Tell us how your order went";
            case SUGGESTION -> "Suggest an idea for the stall";
            case SIGNUP -> "Create your account";
            case PROFILE_COMPLETE -> "Complete your profile";
            case DAILY_VISIT -> "Drop by the website";
            case PRODUCT_VIEW -> "Browse the shelf";
            case WISHLIST -> "Save a book to favourites";
            case ADD_TO_CART -> "Add a book to your bag";
            case SHARE_CLICK -> "Share a book with a friend";
            case NOTIF_OPT_IN -> "Turn on updates";
            default -> t.name().replace('_', ' ').toLowerCase();
        };
    }
}
