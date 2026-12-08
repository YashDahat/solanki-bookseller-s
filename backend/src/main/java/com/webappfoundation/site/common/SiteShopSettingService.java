package com.webappfoundation.site.common;

import com.webappfoundation.service.AuditService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Get-or-create access to the single {@link SiteShopSetting} row, plus the audited admin update. */
@Service
public class SiteShopSettingService {

    private static final String UPI_PATTERN = "^[A-Za-z0-9.\\-_]{2,}@[A-Za-z]{2,}$";

    private final SiteShopSettingRepository repository;
    private final AuditService auditService;

    public SiteShopSettingService(SiteShopSettingRepository repository, AuditService auditService) {
        this.repository = repository;
        this.auditService = auditService;
    }

    @Transactional
    public SiteShopSetting get() {
        return repository.findFirstByOrderByIdAsc()
                .orElseGet(() -> repository.save(SiteShopSetting.builder().updatedAt(Instant.now()).build()));
    }

    @Transactional
    public SiteShopSetting update(SiteShopSettingsRequest req) {
        List<String> errors = new ArrayList<>();
        if (req.getDeliveryFeeRupees() != null && (req.getDeliveryFeeRupees() < 0 || req.getDeliveryFeeRupees() > 2000)) {
            errors.add("Delivery fee must be between 0 and 2000 rupees");
        }
        if (req.getDeliveryPinPrefix() != null && !req.getDeliveryPinPrefix().trim().matches("^[1-9]\\d{0,5}$")) {
            errors.add("Delivery PIN prefix must be 1-6 digits (e.g. 411)");
        }
        if (req.getWhatsappNumber() != null && !req.getWhatsappNumber().trim().matches("^\\d{10,15}$")) {
            errors.add("WhatsApp number must be 10-15 digits with country code, no + or spaces");
        }
        if (req.getReplyByHour() != null && (req.getReplyByHour() < 0 || req.getReplyByHour() > 23)) {
            errors.add("Reply-by hour must be 0-23");
        }
        String upiId = req.getUpiId() == null ? null : req.getUpiId().trim();
        if (upiId != null && !upiId.isEmpty() && (upiId.length() > 80 || !upiId.matches(UPI_PATTERN))) {
            errors.add("UPI ID must look like name@bank (e.g. solanki@okaxis)");
        }
        String payee = req.getUpiPayeeName() == null ? null : req.getUpiPayeeName().trim();
        if (payee != null && payee.length() > 60) {
            errors.add("UPI payee name can be at most 60 characters");
        }
        if (!errors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        }
        SiteShopSetting s = get();
        if (req.getDeliveryEnabled() != null) s.setDeliveryEnabled(req.getDeliveryEnabled());
        if (req.getDeliveryFeeRupees() != null) s.setDeliveryFeeRupees(req.getDeliveryFeeRupees());
        if (req.getDeliveryPinPrefix() != null) s.setDeliveryPinPrefix(req.getDeliveryPinPrefix().trim());
        if (req.getWhatsappNumber() != null) s.setWhatsappNumber(req.getWhatsappNumber().trim());
        if (req.getReplyByHour() != null) s.setReplyByHour(req.getReplyByHour());
        if (upiId != null) s.setUpiId(upiId.isEmpty() ? null : upiId);
        if (payee != null) s.setUpiPayeeName(payee.isEmpty() ? null : payee);
        s.setUpdatedAt(Instant.now());
        SiteShopSetting saved = repository.save(s);
        auditService.record("SITE_SHOP_SETTINGS_UPDATED", "SUCCESS", "SITE_SHOP_SETTING", String.valueOf(saved.getId()),
                "deliveryEnabled=" + saved.isDeliveryEnabled() + " fee=" + saved.getDeliveryFeeRupees()
                        + " pinPrefix=" + saved.getDeliveryPinPrefix() + " replyByHour=" + saved.getReplyByHour()
                        + " upiConfigured=" + (saved.getUpiId() != null));
        return saved;
    }

    /** True when {@code pincode} is a 6-digit PIN starting with the configured delivery prefix. */
    public boolean pincodeDeliverable(String pincode) {
        if (pincode == null) return false;
        String pin = pincode.trim();
        String prefix = get().getDeliveryPinPrefix();
        return pin.matches("^\\d{6}$") && pin.startsWith(prefix == null ? "" : prefix);
    }
}
