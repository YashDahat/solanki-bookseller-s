package com.webappfoundation.site.purchasing;

import com.webappfoundation.dto.BulkUploadResult;
import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.service.SpreadsheetParser;
import com.webappfoundation.site.books.SiteBookService;
import com.webappfoundation.site.common.SiteValidation;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Suppliers (distributors) + which supplier each book is restocked from. All admin writes audited. */
@Service
public class SiteSupplierService {

    private final SiteSupplierRepository repository;
    private final SiteBookSupplierRepository linkRepository;
    private final SiteBookService bookService;
    private final AuditService auditService;
    private final SpreadsheetParser spreadsheetParser;

    public SiteSupplierService(SiteSupplierRepository repository, SiteBookSupplierRepository linkRepository,
                               SiteBookService bookService, AuditService auditService,
                               SpreadsheetParser spreadsheetParser) {
        this.repository = repository;
        this.linkRepository = linkRepository;
        this.bookService = bookService;
        this.auditService = auditService;
        this.spreadsheetParser = spreadsheetParser;
    }

    public List<SiteSupplierDto> list() {
        Map<Long, Integer> counts = new HashMap<>();
        for (SiteBookSupplier l : linkRepository.findAll()) counts.merge(l.getSupplierId(), 1, Integer::sum);
        return repository.findAllByOrderBySupplierNameAsc().stream()
                .map(s -> toDto(s, counts.getOrDefault(s.getId(), 0)))
                .toList();
    }

    public SiteSupplier find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Supplier not found: " + id));
    }

    /** Supplier by id, or null (for unassigned / deleted). */
    public SiteSupplier findOrNull(Long id) {
        return id == null ? null : repository.findById(id).orElse(null);
    }

    /** bookId → supplierId for every linked book. */
    public Map<Long, Long> assignmentMap() {
        Map<Long, Long> out = new LinkedHashMap<>();
        for (SiteBookSupplier l : linkRepository.findAll()) out.put(l.getBookId(), l.getSupplierId());
        return out;
    }

    public List<Map<String, Object>> assignments() {
        List<Map<String, Object>> out = new ArrayList<>();
        assignmentMap().forEach((bookId, supplierId) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("bookId", bookId);
            m.put("supplierId", supplierId);
            out.add(m);
        });
        return out;
    }

    @Transactional
    public SiteSupplierDto create(SiteSupplierRequest req) {
        List<String> errors = validate(req, null);
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        Instant now = Instant.now();
        SiteSupplier s = SiteSupplier.builder().createdAt(now).build();
        apply(s, req, now);
        SiteSupplier saved = repository.save(s);
        auditService.record("SITE_SUPPLIER_CREATED", "SUCCESS", "SITE_SUPPLIER", String.valueOf(saved.getId()),
                "name=" + saved.getSupplierName());
        return toDto(saved, 0);
    }

    @Transactional
    public SiteSupplierDto update(Long id, SiteSupplierRequest req) {
        SiteSupplier s = find(id);
        List<String> errors = validate(req, s);
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        apply(s, req, Instant.now());
        SiteSupplier saved = repository.save(s);
        auditService.record("SITE_SUPPLIER_UPDATED", "SUCCESS", "SITE_SUPPLIER", String.valueOf(id),
                "name=" + saved.getSupplierName() + " active=" + saved.isActive());
        return toDto(saved, linkRepository.findBySupplierId(id).size());
    }

    @Transactional
    public void delete(Long id) {
        SiteSupplier s = find(id);
        List<SiteBookSupplier> links = linkRepository.findBySupplierId(id);
        linkRepository.deleteAll(links);
        repository.delete(s);
        auditService.record("SITE_SUPPLIER_DELETED", "SUCCESS", "SITE_SUPPLIER", String.valueOf(id),
                "name=" + s.getSupplierName() + " unlinkedBooks=" + links.size());
    }

    /** Link books to a supplier (or unlink when supplierId is null). */
    @Transactional
    public int assign(SiteSupplierAssignRequest req) {
        if (req == null || req.getBookIds() == null || req.getBookIds().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose at least one book");
        }
        if (req.getBookIds().size() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At most 1000 books at a time");
        }
        if (req.getSupplierId() != null) find(req.getSupplierId());
        int changed = 0;
        for (Long bookId : req.getBookIds()) {
            if (bookId == null || !bookService.exists(bookId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Book not found: " + bookId);
            }
            changed += link(bookId, req.getSupplierId()) ? 1 : 0;
        }
        auditService.record("SITE_SUPPLIER_ASSIGNED", "SUCCESS", "SITE_SUPPLIER",
                req.getSupplierId() == null ? null : String.valueOf(req.getSupplierId()),
                "books=" + req.getBookIds().size() + " changed=" + changed);
        return changed;
    }

    /** Set (or clear) the supplier of one book. Returns true when something changed. Not audited (callers audit). */
    @Transactional
    public boolean link(Long bookId, Long supplierId) {
        SiteBookSupplier existing = linkRepository.findFirstByBookId(bookId).orElse(null);
        if (supplierId == null) {
            if (existing == null) return false;
            linkRepository.delete(existing);
            return true;
        }
        if (existing == null) {
            linkRepository.save(SiteBookSupplier.builder().bookId(bookId).supplierId(supplierId).build());
            return true;
        }
        if (supplierId.equals(existing.getSupplierId())) return false;
        existing.setSupplierId(supplierId);
        linkRepository.save(existing);
        return true;
    }

    /** Columns: supplierName (or name), marketArea (or area), contactName, whatsappNumber, contactEmail, notes. Same name → skipped. */
    @Transactional
    public BulkUploadResult bulkImport(MultipartFile file) {
        BulkUploadResult result = BulkUploadResult.builder().build();
        List<Map<String, String>> rows = spreadsheetParser.parse(file);
        int rowNum = 1;
        for (Map<String, String> row : rows) {
            rowNum++;
            SiteSupplierRequest req = new SiteSupplierRequest();
            req.setSupplierName(first(row, "suppliername", "name"));
            req.setMarketArea(first(row, "marketarea", "area"));
            req.setContactName(row.get("contactname"));
            req.setWhatsappNumber(first(row, "whatsappnumber", "whatsapp"));
            req.setContactEmail(first(row, "contactemail", "email"));
            req.setSupplierNotes(first(row, "suppliernotes", "notes"));
            req.setActive(true);
            List<String> errors = validate(req, null);
            if (!errors.isEmpty()) {
                result.addError(rowNum, String.join("; ", errors));
                continue;
            }
            if (repository.findFirstBySupplierNameIgnoreCase(req.getSupplierName().trim()).isPresent()) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            Instant now = Instant.now();
            SiteSupplier s = SiteSupplier.builder().createdAt(now).build();
            apply(s, req, now);
            repository.save(s);
            result.setCreated(result.getCreated() + 1);
        }
        auditService.record("SITE_SUPPLIER_BULK_IMPORT", "SUCCESS", "SITE_SUPPLIER", null,
                "created=" + result.getCreated() + " skipped=" + result.getSkipped() + " failed=" + result.getFailed());
        return result;
    }

    // ── Helpers ──

    /** WhatsApp digits with country code: a bare 10-digit Indian mobile gets 91 in front. */
    public static String normaliseWhatsapp(String raw) {
        String d = SiteValidation.trimToNull(raw);
        if (d == null) return null;
        d = d.replaceAll("[^\\d]", "");
        if (d.matches("^[6-9]\\d{9}$")) d = "91" + d;
        return d;
    }

    public SiteSupplierDto toDto(SiteSupplier s, int bookCount) {
        return SiteSupplierDto.builder()
                .id(s.getId()).supplierName(s.getSupplierName()).marketArea(s.getMarketArea())
                .contactName(s.getContactName()).whatsappNumber(s.getWhatsappNumber())
                .contactEmail(s.getContactEmail()).supplierNotes(s.getSupplierNotes())
                .active(s.isActive()).demo(s.isDemo()).bookCount(bookCount)
                .createdAt(s.getCreatedAt()).updatedAt(s.getUpdatedAt())
                .build();
    }

    private List<String> validate(SiteSupplierRequest r, SiteSupplier existing) {
        List<String> errors = new ArrayList<>();
        if (r == null) {
            errors.add("Supplier details are required");
            return errors;
        }
        int nameLen = SiteValidation.length(r.getSupplierName());
        if (nameLen < 2 || nameLen > 120) errors.add("Supplier name is required (2-120 characters)");
        if (nameLen >= 2) {
            repository.findFirstBySupplierNameIgnoreCase(r.getSupplierName().trim())
                    .filter(o -> existing == null || !o.getId().equals(existing.getId()))
                    .ifPresent(o -> errors.add("Another supplier already has this name"));
        }
        if (SiteValidation.length(r.getMarketArea()) > 80) errors.add("Area max 80 characters");
        if (SiteValidation.length(r.getContactName()) > 80) errors.add("Contact name max 80 characters");
        String wa = normaliseWhatsapp(r.getWhatsappNumber());
        if (wa != null && !wa.matches("^\\d{10,15}$")) errors.add("WhatsApp number must be 10-15 digits");
        String email = SiteValidation.trimToNull(r.getContactEmail());
        if (email != null && (email.length() > 120 || !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))) {
            errors.add("Email must look like name@example.com");
        }
        if (SiteValidation.length(r.getSupplierNotes()) > 280) errors.add("Notes max 280 characters");
        return errors;
    }

    private void apply(SiteSupplier s, SiteSupplierRequest r, Instant now) {
        s.setSupplierName(r.getSupplierName().trim());
        s.setMarketArea(SiteValidation.trimToNull(r.getMarketArea()));
        s.setContactName(SiteValidation.trimToNull(r.getContactName()));
        s.setWhatsappNumber(normaliseWhatsapp(r.getWhatsappNumber()));
        s.setContactEmail(SiteValidation.trimToNull(r.getContactEmail()));
        s.setSupplierNotes(SiteValidation.trimToNull(r.getSupplierNotes()));
        if (r.getActive() != null) s.setActive(r.getActive());
        if (r.getDemo() != null) s.setDemo(r.getDemo());
        s.setUpdatedAt(now);
    }

    private static String first(Map<String, String> row, String... keys) {
        for (String k : keys) {
            String v = SiteValidation.trimToNull(row.get(k));
            if (v != null) return v;
        }
        return null;
    }
}
