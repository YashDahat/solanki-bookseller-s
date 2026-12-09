package com.webappfoundation.site.books;

import com.webappfoundation.dto.CartLineInput;
import com.webappfoundation.dto.OrderDto;
import com.webappfoundation.dto.PlaceOrderRequest;
import com.webappfoundation.dto.QuoteRequest;
import com.webappfoundation.dto.QuoteResponse;
import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.model.FulfillmentType;
import com.webappfoundation.model.PaymentMode;
import com.webappfoundation.model.UserAddress;
import com.webappfoundation.service.AddressService;
import com.webappfoundation.service.OrderService;
import com.webappfoundation.site.common.SiteDeliveryConnector;
import com.webappfoundation.site.common.SiteShopHours;
import com.webappfoundation.site.common.SiteShopSetting;
import com.webappfoundation.site.common.SiteShopSettingService;
import com.webappfoundation.site.common.SiteValidation;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Book checkout: validates the order details server-side, then places the order through the fenced
 * {@link OrderService} (re-priced, one workflow) and stores the details keyed by orderId, in one transaction.
 */
@Service
public class SiteBookOrderService {

    private static final List<String> PASS_THROUGH_SELECTIONS = List.of("loyalty.coins", "loyalty.discount");
    private static final int MAX_QTY_PER_LINE = 20;

    private final OrderService orderService;
    private final AddressService addressService;
    private final SiteShopSettingService settingService;
    private final SiteBookOrderDetailRepository detailRepository;

    public SiteBookOrderService(OrderService orderService, AddressService addressService,
                                SiteShopSettingService settingService, SiteBookOrderDetailRepository detailRepository) {
        this.orderService = orderService;
        this.addressService = addressService;
        this.settingService = settingService;
        this.detailRepository = detailRepository;
    }

    /** Field-level validation of the details (items/address ownership included when userId is known). */
    public Map<String, String> validate(Integer userId, SiteBookOrderRequest req, boolean checkItems) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (req == null) {
            errors.put("form", "Order details are required");
            return errors;
        }
        if (checkItems) {
            if (req.getItems() == null || req.getItems().isEmpty()) {
                errors.put("items", "Your bag is empty");
            } else {
                for (CartLineInput line : req.getItems()) {
                    if (!SiteBookCatalogResolver.ITEM_TYPE.equals(line.getItemType())) {
                        errors.put("items", "Only books can be ordered here — send other requests separately");
                        break;
                    }
                    if (line.getQuantity() < 1 || line.getQuantity() > MAX_QTY_PER_LINE) {
                        errors.put("items", "Quantity must be between 1 and " + MAX_QTY_PER_LINE + " per book");
                        break;
                    }
                }
            }
        }
        if (req.getFulfilment() == null) {
            errors.put("fulfilment", "Choose pickup at the stall or Pune delivery");
        }
        LocalDate today = SiteShopHours.today();
        boolean pickup = req.getFulfilment() == SiteFulfilment.PICKUP;
        if (pickup && req.getPickupDate() == null) {
            errors.put("pickupDate", "Choose a pickup date");
        }
        if (req.getPickupDate() != null) {
            LocalDate d = req.getPickupDate();
            if (d.isBefore(today) || d.isAfter(today.plusDays(7))) {
                errors.put("pickupDate", "Pick a date from today to 7 days ahead");
            } else if (d.getDayOfWeek() == DayOfWeek.MONDAY) {
                errors.put("pickupDate", "The stall is closed on Mondays — pick another day");
            } else if (d.equals(today)) {
                ZonedDateTime now = SiteShopHours.now();
                LocalTime close = SiteShopHours.close(d.getDayOfWeek());
                if (close != null && !now.toLocalTime().isBefore(close.minusMinutes(30))) {
                    errors.put("pickupDate", "The stall is closing for today — pick another day");
                }
            }
        }
        if (pickup && req.getPickupWindow() == null) {
            errors.put("pickupWindow", "Choose a pickup time");
        }
        if (pickup && req.getPickupWindow() == SitePickupWindow.HOLD_2H && req.getPickupDate() != null
                && !req.getPickupDate().equals(today)) {
            errors.put("pickupWindow", "\"Within 2 hours\" is only for pickups today");
        }
        if (req.getFulfilment() == SiteFulfilment.DELIVERY) {
            SiteShopSetting s = settingService.get();
            if (!s.isDeliveryEnabled()) {
                errors.put("fulfilment", "Delivery is paused right now — please choose pickup");
            }
            if (req.getAddressId() == null) {
                errors.put("addressId", "Choose a delivery address");
            } else if (userId != null) {
                try {
                    UserAddress a = addressService.requireOwned(userId, req.getAddressId());
                    if (!settingService.pincodeDeliverable(a.getPincode())) {
                        errors.put("addressId", "We deliver only within Pune (PIN " + s.getDeliveryPinPrefix() + "xxx)");
                    }
                } catch (ResourceNotFoundException | ResponseStatusException e) {
                    errors.put("addressId", "Choose one of your saved addresses");
                }
            }
        }
        String wa = SiteValidation.trimToNull(req.getWhatsappPhone());
        if (wa != null && !SiteValidation.validMobile(wa)) {
            errors.put("whatsappPhone", "Enter a 10-digit mobile number starting with 6-9");
        }
        if (SiteValidation.length(req.getGiftNote()) > 200) {
            errors.put("giftNote", "Gift note can be at most 200 characters");
        }
        return errors;
    }

    @Transactional
    public Map<String, Object> place(Integer userId, SiteBookOrderRequest req) {
        Map<String, String> errors = validate(userId, req, true);
        if (!errors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join(" · ", errors.values()));
        }
        boolean delivery = req.getFulfilment() == SiteFulfilment.DELIVERY;
        Map<String, String> selections = new HashMap<>();
        if (req.getConnectorSelections() != null) {
            for (String key : PASS_THROUGH_SELECTIONS) {
                String v = req.getConnectorSelections().get(key);
                if (v != null && !v.isBlank()) selections.put(key, v);
            }
        }
        if (delivery) {
            selections.put(SiteDeliveryConnector.ID, SiteDeliveryConnector.OPTION_PUNE);
        }
        OrderDto order = orderService.placeOrder(userId, PlaceOrderRequest.builder()
                .items(req.getItems())
                .fulfillmentType(delivery ? FulfillmentType.DELIVERY : FulfillmentType.SELF_PICKUP)
                .paymentMode(PaymentMode.ONLINE)
                .addressId(delivery ? req.getAddressId() : null)
                .connectorSelections(selections)
                .build());
        String pincode = null;
        if (delivery) {
            pincode = addressService.requireOwned(userId, req.getAddressId()).getPincode();
        }
        SiteBookOrderDetail detail = detailRepository.save(SiteBookOrderDetail.builder()
                .orderId(order.getId())
                .userId(userId)
                .fulfilment(req.getFulfilment())
                .pickupDate(req.getPickupDate())
                .pickupWindow(delivery ? null : req.getPickupWindow())
                .addressId(delivery ? req.getAddressId() : null)
                .deliveryPincode(pincode == null ? null : pincode.trim())
                .whatsappPhone(SiteValidation.trimToNull(req.getWhatsappPhone()) == null ? null
                        : SiteValidation.normalisePhone(req.getWhatsappPhone()))
                .giftNote(SiteValidation.trimToNull(req.getGiftNote()))
                .createdAt(Instant.now())
                .build());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("order", order);
        out.put("details", toDto(detail));
        return out;
    }

    /** Checkout preview: subtotal + applicable options (Pune delivery fee, coins), demo courier options hidden. */
    public QuoteResponse quote(Integer userId, List<CartLineInput> items, SiteFulfilment fulfilment) {
        QuoteResponse q = orderService.quote(userId, QuoteRequest.builder()
                .items(items)
                .fulfillmentType(fulfilment == SiteFulfilment.DELIVERY ? FulfillmentType.DELIVERY : FulfillmentType.SELF_PICKUP)
                .build());
        if (q.getOptions() != null) {
            List<QuoteResponse.Option> kept = new ArrayList<>();
            for (QuoteResponse.Option o : q.getOptions()) {
                if ("delivery.demo".equals(o.getConnectorId())) continue;
                kept.add(o);
            }
            q.setOptions(kept);
        }
        return q;
    }

    public SiteBookOrderDetailDto detailsForOwner(Integer userId, Long orderId) {
        SiteBookOrderDetail d = detailRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("No book-order details for order " + orderId));
        if (!d.getUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your order");
        }
        return toDto(d);
    }

    public SiteBookOrderDetailDto detailsForAdmin(Long orderId) {
        return toDto(detailRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("No book-order details for order " + orderId)));
    }

    public List<SiteBookOrderDetailDto> recentForAdmin() {
        return detailRepository.findTop200ByOrderByCreatedAtDesc().stream().map(this::toDto).toList();
    }

    /** Pickup dates (today..+7, Mondays excluded, today dropped once it's within 30 min of closing) + windows. */
    public Map<String, Object> pickupOptions() {
        SiteShopSetting s = settingService.get();
        LocalDate today = SiteShopHours.today();
        ZonedDateTime now = SiteShopHours.now();
        List<Map<String, Object>> dates = new ArrayList<>();
        for (int i = 0; i <= 7; i++) {
            LocalDate d = today.plusDays(i);
            if (SiteShopHours.closedOn(d.getDayOfWeek())) continue;
            LocalTime close = SiteShopHours.close(d.getDayOfWeek());
            if (i == 0 && !now.toLocalTime().isBefore(close.minusMinutes(30))) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date", d.toString());
            m.put("day", d.getDayOfWeek().name());
            m.put("today", i == 0);
            m.put("open", SiteShopHours.open(d.getDayOfWeek()).toString());
            m.put("close", close.toString());
            dates.add(m);
        }
        List<Map<String, Object>> windows = new ArrayList<>();
        for (SitePickupWindow w : SitePickupWindow.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", w.name());
            m.put("label", w.getLabel());
            m.put("todayOnly", w == SitePickupWindow.HOLD_2H);
            windows.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dates", dates);
        out.put("windows", windows);
        out.put("deliveryEnabled", s.isDeliveryEnabled());
        out.put("deliveryFeeRupees", s.getDeliveryFeeRupees());
        out.put("deliveryPinPrefix", s.getDeliveryPinPrefix());
        return out;
    }

    private SiteBookOrderDetailDto toDto(SiteBookOrderDetail d) {
        return SiteBookOrderDetailDto.builder()
                .orderId(d.getOrderId())
                .fulfilment(d.getFulfilment())
                .pickupDate(d.getPickupDate())
                .pickupWindow(d.getPickupWindow())
                .pickupWindowLabel(d.getPickupWindow() == null ? null : d.getPickupWindow().getLabel())
                .addressId(d.getAddressId())
                .deliveryPincode(d.getDeliveryPincode())
                .whatsappPhone(d.getWhatsappPhone())
                .giftNote(d.getGiftNote())
                .createdAt(d.getCreatedAt())
                .build();
    }
}
