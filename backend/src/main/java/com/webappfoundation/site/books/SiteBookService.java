package com.webappfoundation.site.books;

import com.webappfoundation.dto.BulkUploadResult;
import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.service.SpreadsheetParser;
import com.webappfoundation.site.common.SiteValidation;
import com.webappfoundation.site.engagement.SiteFavouriteRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Books: public browse/search, admin CRUD + shelf status + bulk import (all admin writes audited). */
@Service
public class SiteBookService {

    private final SiteBookRepository repository;
    private final SiteFavouriteRepository favouriteRepository;
    private final AuditService auditService;
    private final SpreadsheetParser spreadsheetParser;

    public SiteBookService(SiteBookRepository repository, SiteFavouriteRepository favouriteRepository,
                           AuditService auditService, SpreadsheetParser spreadsheetParser) {
        this.repository = repository;
        this.favouriteRepository = favouriteRepository;
        this.auditService = auditService;
        this.spreadsheetParser = spreadsheetParser;
    }

    // ── Public ──

    public SitePage<SiteBookDto> search(String q, SiteBookGenre genre, SiteShelfStatus status, Boolean featured,
                                        int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        String needle = q == null ? null : q.trim().toLowerCase(Locale.ROOT);
        String isbnNeedle = needle == null ? null : needle.replaceAll("[\\s\\-]", "");
        List<SiteBook> matches = repository.findByActiveTrue().stream()
                .filter(b -> genre == null || b.getGenre() == genre)
                .filter(b -> status == null || b.getShelfStatus() == status)
                .filter(b -> featured == null || b.isFeatured() == featured)
                .filter(b -> needle == null || needle.isEmpty()
                        || contains(b.getTitle(), needle) || contains(b.getAuthor(), needle)
                        || (b.getIsbn13() != null && !isbnNeedle.isEmpty() && b.getIsbn13().contains(isbnNeedle)))
                .sorted(Comparator.comparing(SiteBook::isFeatured).reversed()
                        .thenComparing(b -> b.getShelfStatus().ordinal())
                        .thenComparing(b -> b.getTitle().toLowerCase(Locale.ROOT)))
                .toList();
        int from = Math.min(safePage * safeSize, matches.size());
        int to = Math.min(from + safeSize, matches.size());
        List<SiteBookDto> content = matches.subList(from, to).stream().map(this::toDto).toList();
        int totalPages = (int) Math.ceil(matches.size() / (double) safeSize);
        return new SitePage<>(content, safePage, safeSize, matches.size(), totalPages);
    }

    public SiteBookDto getBySlug(String slug) {
        SiteBook b = repository.findBySlug(slug)
                .filter(SiteBook::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + slug));
        SiteBookDto dto = toDto(b);
        dto.setRelated(repository.findByActiveTrue().stream()
                .filter(o -> !o.getId().equals(b.getId()) && o.getGenre() == b.getGenre())
                .sorted(Comparator.comparing(SiteBook::isFeatured).reversed()
                        .thenComparing(o -> o.getShelfStatus().ordinal()))
                .limit(4)
                .map(this::toDto)
                .toList());
        return dto;
    }

    public List<Map<String, Object>> genres() {
        Map<SiteBookGenre, Long> counts = new EnumMap<>(SiteBookGenre.class);
        for (SiteBook b : repository.findByActiveTrue()) {
            counts.merge(b.getGenre(), 1L, Long::sum);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (SiteBookGenre g : SiteBookGenre.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", g.name());
            m.put("label", g.getLabel());
            m.put("count", counts.getOrDefault(g, 0L));
            out.add(m);
        }
        return out;
    }

    /** Active books by id (any status), for favourites and reply picks. */
    public Map<Long, SiteBookDto> byIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) return Map.of();
        return repository.findByIdIn(ids).stream()
                .collect(Collectors.toMap(SiteBook::getId, this::toDto, (a, b) -> a));
    }

    public boolean exists(Long id) {
        return id != null && repository.existsById(id);
    }

    // ── Admin ──

    public List<SiteBookDto> adminList() {
        return repository.findAllByOrderByTitleAsc().stream().map(this::toDto).toList();
    }

    public SiteBookDto adminGet(Long id) {
        return toDto(find(id));
    }

    @Transactional
    public SiteBookDto create(SiteBookUpsertRequest req) {
        List<String> errors = validate(req, null);
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        Instant now = Instant.now();
        SiteBook b = SiteBook.builder().createdAt(now).build();
        apply(b, req, now);
        b.setSlug(uniqueSlug(SiteValidation.trimToNull(req.getSlug()) != null ? req.getSlug() : b.getTitle(), null));
        SiteBook saved = repository.save(b);
        auditService.record("SITE_BOOK_CREATED", "SUCCESS", "SITE_BOOK", String.valueOf(saved.getId()),
                "slug=" + saved.getSlug() + " status=" + saved.getShelfStatus());
        return toDto(saved);
    }

    @Transactional
    public SiteBookDto update(Long id, SiteBookUpsertRequest req) {
        SiteBook b = find(id);
        List<String> errors = validate(req, b);
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        Instant now = Instant.now();
        apply(b, req, now);
        String wantedSlug = SiteValidation.trimToNull(req.getSlug());
        if (wantedSlug != null && !SiteValidation.slugify(wantedSlug).equals(b.getSlug())) {
            b.setSlug(uniqueSlug(wantedSlug, b.getId()));
        }
        SiteBook saved = repository.save(b);
        auditService.record("SITE_BOOK_UPDATED", "SUCCESS", "SITE_BOOK", String.valueOf(saved.getId()),
                "slug=" + saved.getSlug() + " status=" + saved.getShelfStatus() + " active=" + saved.isActive());
        return toDto(saved);
    }

    @Transactional
    public void delete(Long id) {
        SiteBook b = find(id);
        favouriteRepository.deleteAll(favouriteRepository.findByBookId(id));
        repository.delete(b);
        auditService.record("SITE_BOOK_DELETED", "SUCCESS", "SITE_BOOK", String.valueOf(id), "slug=" + b.getSlug());
    }

    @Transactional
    public SiteBookDto setShelfStatus(Long id, SiteShelfStatus status) {
        if (status == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "shelfStatus is required");
        SiteBook b = find(id);
        SiteShelfStatus before = b.getShelfStatus();
        Instant now = Instant.now();
        b.setShelfStatus(status);
        b.setShelfUpdatedAt(now);
        b.setUpdatedAt(now);
        SiteBook saved = repository.save(b);
        auditService.record("SITE_BOOK_SHELF_STATUS", "SUCCESS", "SITE_BOOK", String.valueOf(id),
                before + " -> " + status);
        return toDto(saved);
    }

    /** Columns: title, author, isbn13, genre, format, price, mrp, shelfStatus, shelfLocation, staffNote, featured
     *  (+ optional slug, coverImageUrl, demo). Existing slug or ISBN → skipped. */
    @Transactional
    public BulkUploadResult bulkImport(MultipartFile file) {
        BulkUploadResult result = BulkUploadResult.builder().build();
        List<Map<String, String>> rows = spreadsheetParser.parse(file);
        int rowNum = 1;
        for (Map<String, String> row : rows) {
            rowNum++;
            try {
                SiteBookUpsertRequest req = new SiteBookUpsertRequest();
                req.setTitle(row.get("title"));
                req.setAuthor(row.get("author"));
                req.setIsbn13(SiteValidation.trimToNull(row.get("isbn13")));
                req.setGenre(parseEnum(SiteBookGenre.class, row.get("genre"), "genre"));
                req.setFormat(parseEnum(SiteBookFormat.class, row.getOrDefault("format", "PAPERBACK"), "format"));
                req.setPriceRupees(SiteValidation.parseInt(row.get("price")));
                req.setMrpRupees(SiteValidation.parseInt(row.get("mrp")));
                String status = row.get("shelfstatus");
                req.setShelfStatus(status == null || status.isBlank() ? SiteShelfStatus.ON_SHELF
                        : parseEnum(SiteShelfStatus.class, status, "shelfStatus"));
                req.setShelfLocation(row.get("shelflocation"));
                req.setStaffNote(row.get("staffnote"));
                req.setCoverImageUrl(row.get("coverimageurl"));
                req.setFeatured(SiteValidation.parseBool(row.get("featured"), false));
                req.setDemo(SiteValidation.parseBool(row.get("demo"), false));
                req.setActive(true);
                req.setSlug(row.get("slug"));
                List<String> errors = validate(req, null);
                if (!errors.isEmpty()) {
                    result.addError(rowNum, String.join("; ", errors));
                    continue;
                }
                String slugBase = SiteValidation.trimToNull(req.getSlug()) != null ? req.getSlug() : req.getTitle();
                String isbn = req.getIsbn13() == null ? null : SiteValidation.normaliseIsbn(req.getIsbn13());
                if (repository.existsBySlug(SiteValidation.slugify(slugBase))
                        || (isbn != null && repository.findFirstByIsbn13(isbn).isPresent())) {
                    result.setSkipped(result.getSkipped() + 1);
                    continue;
                }
                Instant now = Instant.now();
                SiteBook b = SiteBook.builder().createdAt(now).build();
                apply(b, req, now);
                b.setSlug(uniqueSlug(slugBase, null));
                repository.save(b);
                result.setCreated(result.getCreated() + 1);
            } catch (IllegalArgumentException e) {
                result.addError(rowNum, e.getMessage());
            }
        }
        auditService.record("SITE_BOOK_BULK_IMPORT", "SUCCESS", "SITE_BOOK", null,
                "created=" + result.getCreated() + " skipped=" + result.getSkipped() + " failed=" + result.getFailed());
        return result;
    }

    // ── Helpers ──

    public SiteBookDto toDto(SiteBook b) {
        return SiteBookDto.builder()
                .id(b.getId())
                .itemType(SiteBookCatalogResolver.ITEM_TYPE)
                .slug(b.getSlug())
                .title(b.getTitle())
                .author(b.getAuthor())
                .isbn13(b.getIsbn13())
                .genre(b.getGenre())
                .genreLabel(b.getGenre() == null ? null : b.getGenre().getLabel())
                .format(b.getFormat())
                .priceRupees(b.getPriceRupees())
                .mrpRupees(b.getMrpRupees())
                .shelfStatus(b.getShelfStatus())
                .shelfUpdatedAt(b.getShelfUpdatedAt())
                .shelfLocation(b.getShelfLocation())
                .staffNote(b.getStaffNote())
                .coverImageUrl(b.getCoverImageUrl())
                .featured(b.isFeatured())
                .active(b.isActive())
                .demo(b.isDemo())
                .orderable(b.isActive() && b.getShelfStatus() != SiteShelfStatus.OUT_OF_PRINT)
                .workflowCode(b.getWorkflowCode())
                .createdAt(b.getCreatedAt())
                .updatedAt(b.getUpdatedAt())
                .build();
    }

    private SiteBook find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Book not found: " + id));
    }

    private List<String> validate(SiteBookUpsertRequest r, SiteBook existing) {
        List<String> errors = new ArrayList<>();
        int titleLen = SiteValidation.length(r.getTitle());
        if (titleLen < 1 || titleLen > 200) errors.add("Title is required (max 200 characters)");
        int authorLen = SiteValidation.length(r.getAuthor());
        if (authorLen < 1 || authorLen > 120) errors.add("Author is required (max 120 characters)");
        String isbn = SiteValidation.trimToNull(r.getIsbn13());
        if (isbn != null) {
            if (!SiteValidation.validIsbn13(isbn)) {
                errors.add("ISBN-13 must be 13 digits with a valid check digit");
            } else {
                repository.findFirstByIsbn13(SiteValidation.normaliseIsbn(isbn))
                        .filter(o -> existing == null || !o.getId().equals(existing.getId()))
                        .ifPresent(o -> errors.add("Another book already has this ISBN"));
            }
        }
        if (r.getGenre() == null) errors.add("Genre is required");
        if (r.getFormat() == null) errors.add("Format is required");
        if (r.getPriceRupees() == null || r.getPriceRupees() < 1 || r.getPriceRupees() > 200000) {
            errors.add("Price must be between ₹1 and ₹2,00,000");
        }
        if (r.getMrpRupees() != null && r.getPriceRupees() != null && r.getMrpRupees() < r.getPriceRupees()) {
            errors.add("MRP cannot be lower than the price");
        }
        if (r.getShelfStatus() == null) errors.add("Shelf status is required");
        if (SiteValidation.length(r.getShelfLocation()) > 80) errors.add("Shelf location max 80 characters");
        if (SiteValidation.length(r.getStaffNote()) > 280) errors.add("Staff note max 280 characters");
        if (SiteValidation.length(r.getCoverImageUrl()) > 500) errors.add("Cover image URL max 500 characters");
        String slug = SiteValidation.trimToNull(r.getSlug());
        if (slug != null && SiteValidation.slugify(slug).isEmpty()) errors.add("Slug must contain letters or digits");
        if (slug == null && existing == null && titleLen > 0 && SiteValidation.slugify(r.getTitle()).isEmpty()) {
            errors.add("Add a slug: the title has no letters or digits to build one from");
        }
        return errors;
    }

    private void apply(SiteBook b, SiteBookUpsertRequest r, Instant now) {
        b.setTitle(r.getTitle().trim());
        b.setAuthor(r.getAuthor().trim());
        String isbn = SiteValidation.trimToNull(r.getIsbn13());
        b.setIsbn13(isbn == null ? null : SiteValidation.normaliseIsbn(isbn));
        b.setGenre(r.getGenre());
        b.setFormat(r.getFormat());
        b.setPriceRupees(r.getPriceRupees());
        b.setMrpRupees(r.getMrpRupees() == null ? r.getPriceRupees() : r.getMrpRupees());
        if (b.getShelfStatus() != r.getShelfStatus() || b.getShelfUpdatedAt() == null) {
            b.setShelfUpdatedAt(now);
        }
        b.setShelfStatus(r.getShelfStatus());
        b.setShelfLocation(SiteValidation.trimToNull(r.getShelfLocation()));
        b.setStaffNote(SiteValidation.trimToNull(r.getStaffNote()));
        b.setCoverImageUrl(SiteValidation.trimToNull(r.getCoverImageUrl()));
        if (r.getFeatured() != null) b.setFeatured(r.getFeatured());
        if (r.getActive() != null) b.setActive(r.getActive());
        if (r.getDemo() != null) b.setDemo(r.getDemo());
        if (b.getWorkflowCode() == null) b.setWorkflowCode("book_order");
        b.setUpdatedAt(now);
    }

    private String uniqueSlug(String base, Long selfId) {
        String root = SiteValidation.slugify(base);
        if (root.isEmpty()) root = "book";
        String candidate = root;
        int n = 2;
        while (true) {
            var hit = repository.findBySlug(candidate);
            if (hit.isEmpty() || (selfId != null && hit.get().getId().equals(selfId))) return candidate;
            candidate = root + "-" + n++;
        }
    }

    private static boolean contains(String hay, String needle) {
        return hay != null && hay.toLowerCase(Locale.ROOT).contains(needle);
    }

    static <E extends Enum<E>> E parseEnum(Class<E> type, String raw, String field) {
        if (raw == null || raw.isBlank()) return null;
        String key = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_').replace("&", "");
        for (E e : type.getEnumConstants()) {
            if (e.name().equals(key)) return e;
        }
        throw new IllegalArgumentException("Unknown " + field + ": " + raw);
    }

    @SuppressWarnings("unused")
    private static <T> Function<T, T> identity() {
        return Function.identity();
    }
}
