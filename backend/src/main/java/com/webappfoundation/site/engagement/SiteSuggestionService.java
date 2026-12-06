package com.webappfoundation.site.engagement;

import com.webappfoundation.dto.BulkUploadResult;
import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.model.LoyaltyEventType;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.service.LoyaltyEventService;
import com.webappfoundation.service.SpreadsheetParser;
import com.webappfoundation.site.common.SiteValidation;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** "Suggest an idea": customer submit (+SUGGESTION loyalty event), public acted-on list, audited admin CRUD. */
@Service
public class SiteSuggestionService {

    private final SiteSuggestionRepository repository;
    private final LoyaltyEventService loyaltyEventService;
    private final AuditService auditService;
    private final SpreadsheetParser spreadsheetParser;

    public SiteSuggestionService(SiteSuggestionRepository repository, LoyaltyEventService loyaltyEventService,
                                 AuditService auditService, SpreadsheetParser spreadsheetParser) {
        this.repository = repository;
        this.loyaltyEventService = loyaltyEventService;
        this.auditService = auditService;
        this.spreadsheetParser = spreadsheetParser;
    }

    @Transactional
    public SiteSuggestion submit(Integer userId, SiteSuggestionInput in) {
        List<String> errors = validate(in, false);
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        Instant now = Instant.now();
        SiteSuggestion s = repository.save(SiteSuggestion.builder()
                .userId(userId)
                .text(in.getText().trim())
                .area(in.getArea())
                .status(SiteSuggestionStatus.NEW)
                .createdAt(now).updatedAt(now)
                .build());
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("suggestionId", s.getId());
        meta.put("area", s.getArea().name());
        loyaltyEventService.record(userId, LoyaltyEventType.SUGGESTION, null, meta); // never throws
        return s;
    }

    public List<SiteSuggestion> mine(Integer userId) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    /** DONE ideas with a public note — no user identity is exposed. */
    public List<Map<String, Object>> actedOn() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (SiteSuggestion s : repository.findByStatusOrderByUpdatedAtDesc(SiteSuggestionStatus.DONE)) {
            if (SiteValidation.trimToNull(s.getPublicNote()) == null) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", s.getId());
            m.put("text", s.getText());
            m.put("area", s.getArea().name());
            m.put("publicNote", s.getPublicNote());
            m.put("updatedAt", s.getUpdatedAt());
            out.add(m);
            if (out.size() >= 20) break;
        }
        return out;
    }

    // ── Admin ──

    public List<SiteSuggestion> adminList() {
        return repository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional
    public SiteSuggestion create(SiteSuggestionInput in) {
        List<String> errors = validate(in, true);
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        Instant now = Instant.now();
        SiteSuggestion s = repository.save(SiteSuggestion.builder()
                .text(in.getText().trim())
                .area(in.getArea())
                .status(in.getStatus() == null ? SiteSuggestionStatus.NEW : in.getStatus())
                .publicNote(SiteValidation.trimToNull(in.getPublicNote()))
                .createdAt(now).updatedAt(now)
                .build());
        auditService.record("SITE_SUGGESTION_CREATED", "SUCCESS", "SITE_SUGGESTION", String.valueOf(s.getId()),
                "area=" + s.getArea() + " status=" + s.getStatus());
        return s;
    }

    @Transactional
    public SiteSuggestion update(Long id, SiteSuggestionInput in) {
        List<String> errors = validate(in, true);
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        SiteSuggestion s = find(id);
        s.setText(in.getText().trim());
        s.setArea(in.getArea());
        if (in.getStatus() != null) s.setStatus(in.getStatus());
        s.setPublicNote(SiteValidation.trimToNull(in.getPublicNote()));
        s.setUpdatedAt(Instant.now());
        SiteSuggestion saved = repository.save(s);
        auditService.record("SITE_SUGGESTION_UPDATED", "SUCCESS", "SITE_SUGGESTION", String.valueOf(id),
                "area=" + saved.getArea() + " status=" + saved.getStatus());
        return saved;
    }

    @Transactional
    public SiteSuggestion setStatus(Long id, SiteSuggestionInput in) {
        if (in == null || in.getStatus() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status is required");
        }
        if (SiteValidation.length(in.getPublicNote()) > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Public note can be at most 500 characters");
        }
        SiteSuggestion s = find(id);
        SiteSuggestionStatus before = s.getStatus();
        s.setStatus(in.getStatus());
        if (in.getPublicNote() != null) s.setPublicNote(SiteValidation.trimToNull(in.getPublicNote()));
        s.setUpdatedAt(Instant.now());
        SiteSuggestion saved = repository.save(s);
        auditService.record("SITE_SUGGESTION_STATUS", "SUCCESS", "SITE_SUGGESTION", String.valueOf(id),
                before + " -> " + saved.getStatus());
        return saved;
    }

    @Transactional
    public void delete(Long id) {
        SiteSuggestion s = find(id);
        repository.delete(s);
        auditService.record("SITE_SUGGESTION_DELETED", "SUCCESS", "SITE_SUGGESTION", String.valueOf(id), null);
    }

    /** Columns: text, area, status (optional, default NEW), publicNote (optional). */
    @Transactional
    public BulkUploadResult bulkImport(MultipartFile file) {
        BulkUploadResult result = BulkUploadResult.builder().build();
        List<Map<String, String>> rows = spreadsheetParser.parse(file);
        int rowNum = 1;
        for (Map<String, String> row : rows) {
            rowNum++;
            SiteSuggestionInput in = new SiteSuggestionInput();
            in.setText(row.get("text"));
            try {
                in.setArea(parse(SiteSuggestionArea.class, row.getOrDefault("area", "OTHER")));
                String st = row.get("status");
                in.setStatus(st == null || st.isBlank() ? SiteSuggestionStatus.NEW : parse(SiteSuggestionStatus.class, st));
            } catch (IllegalArgumentException e) {
                result.addError(rowNum, e.getMessage());
                continue;
            }
            in.setPublicNote(row.get("publicnote"));
            List<String> errors = validate(in, true);
            if (!errors.isEmpty()) {
                result.addError(rowNum, String.join("; ", errors));
                continue;
            }
            Instant now = Instant.now();
            repository.save(SiteSuggestion.builder()
                    .text(in.getText().trim()).area(in.getArea()).status(in.getStatus())
                    .publicNote(SiteValidation.trimToNull(in.getPublicNote()))
                    .createdAt(now).updatedAt(now).build());
            result.setCreated(result.getCreated() + 1);
        }
        auditService.record("SITE_SUGGESTION_BULK_IMPORT", "SUCCESS", "SITE_SUGGESTION", null,
                "created=" + result.getCreated() + " failed=" + result.getFailed());
        return result;
    }

    private SiteSuggestion find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Suggestion not found: " + id));
    }

    private static List<String> validate(SiteSuggestionInput in, boolean admin) {
        List<String> errors = new ArrayList<>();
        if (in == null) {
            errors.add("Suggestion is required");
            return errors;
        }
        int len = SiteValidation.length(in.getText());
        if (len < 10 || len > 500) errors.add("Your idea needs 10–500 characters");
        if (in.getArea() == null) errors.add("Choose what your idea is about");
        if (admin && SiteValidation.length(in.getPublicNote()) > 500) errors.add("Public note can be at most 500 characters");
        return errors;
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String raw) {
        String key = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        for (E e : type.getEnumConstants()) {
            if (e.name().equals(key)) return e;
        }
        throw new IllegalArgumentException("Unknown " + type.getSimpleName() + ": " + raw);
    }
}
