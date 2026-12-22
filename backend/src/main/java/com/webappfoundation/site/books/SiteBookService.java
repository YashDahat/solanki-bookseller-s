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
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Books: public browse/search, admin CRUD + shelf status + stock + bulk import (all admin writes audited).
 * Zero-Stock Master: titles seeded from distributor bills sit at 0 copies with pendingAudit=true until a shelf
 * verification ({@link #verifyShelf}), a receipt scan or a manual count sets their live stock.
 */
@Service
public class SiteBookService {

    private static final int MAX_STOCK = 100000;
    private static final int MAX_THRESHOLD = 1000;
    private static final int MAX_RECEIVE = 500;
    private static final int MAX_VERIFY_ADD = 500;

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
        String rawIsbn = needle == null ? null : needle.replaceAll("[\\s\\-]", "");
        String as13 = SiteValidation.toIsbn13(rawIsbn);
        String isbnNeedle = as13 != null ? as13 : rawIsbn;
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

    /** Active books by id (any status), for favourites and reply picks (public shape). */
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
        return repository.findAllByOrderByTitleAsc().stream().map(this::toAdminDto).toList();
    }

    public SiteBookDto adminGet(Long id) {
        return toAdminDto(find(id));
    }

    /** Admin search for the stock / counter screens: exact ISBN first, then title/author/ISBN matches. Active only. */
    public List<SiteBookDto> lookup(String q) {
        String needle = SiteValidation.trimToNull(q);
        if (needle == null) return List.of();
        String lower = needle.toLowerCase(Locale.ROOT);
        String digits = needle.replaceAll("[\\s\\-]", "").toUpperCase(Locale.ROOT);
        List<SiteBook> out = new ArrayList<>();
        if (digits.matches("^\\d{13}$") || digits.matches("^\\d{9}[\\dX]$")) {
            String isbn = SiteValidation.toIsbn13(digits);
            if (isbn != null) {
                repository.findFirstByIsbn13(isbn).filter(SiteBook::isActive).ifPresent(out::add);
            }
        }
        String isbnPart = digits.matches("^[\\dX]{3,}$") ? digits : null;
        repository.findByActiveTrue().stream()
                .filter(b -> out.stream().noneMatch(o -> o.getId().equals(b.getId())))
                .filter(b -> contains(b.getTitle(), lower) || contains(b.getAuthor(), lower)
                        || (isbnPart != null && b.getIsbn13() != null && b.getIsbn13().contains(isbnPart)))
                .sorted(Comparator.comparing((SiteBook b) -> b.getTitle().toLowerCase(Locale.ROOT)))
                .limit(20)
                .forEach(out::add);
        return out.stream().limit(20).map(this::toAdminDto).toList();
    }

    /** Tracked, active books at or under their low-stock threshold, lowest stock first. */
    public List<SiteBookDto> lowStock() {
        return repository.findByActiveTrue().stream()
                .filter(SiteBook::trackedStock)
                .filter(b -> !b.awaitingAudit())
                .filter(b -> b.stockCount() <= b.threshold())
                .sorted(Comparator.comparingInt(SiteBook::stockCount)
                        .thenComparing(b -> b.getTitle().toLowerCase(Locale.ROOT)))
                .map(this::toAdminDto)
                .toList();
    }

    /** Receive copies by ISBN scan: {found:true, book} or {found:false, isbn}. */
    @Transactional
    public Map<String, Object> receive(SiteStockReceiveRequest req) {
        String isbn = req == null ? null : SiteValidation.toIsbn13(req.getIsbn());
        if (isbn == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid ISBN-10 or ISBN-13");
        }
        Integer copies = req.getCopies();
        if (copies == null || copies < 1 || copies > MAX_RECEIVE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Copies must be between 1 and " + MAX_RECEIVE);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        SiteBook b = repository.findFirstByIsbn13(isbn).orElse(null);
        if (b == null) {
            out.put("found", false);
            out.put("isbn", isbn);
            return out;
        }
        int before = b.trackedStock() ? b.stockCount() : 0;
        int after = Math.min(before + copies, MAX_STOCK);
        Instant now = Instant.now();
        b.setStockTracked(true);
        b.setStockOnHand(after);
        if (b.getLowStockThreshold() == null) b.setLowStockThreshold(SiteBook.DEFAULT_LOW_STOCK_THRESHOLD);
        if (b.getShelfStatus() == SiteShelfStatus.CAN_SOURCE) {
            b.setShelfStatus(SiteShelfStatus.ON_SHELF);
            b.setShelfUpdatedAt(now);
        }
        boolean wasPending = b.awaitingAudit();
        // Copies scanned in by hand are physically here: that is a shelf verification too.
        b.setPendingAudit(false);
        b.setShelfVerifiedAt(now);
        b.setUpdatedAt(now);
        SiteBook saved = repository.save(b);
        auditService.record("SITE_BOOK_STOCK_RECEIVED", "SUCCESS", "SITE_BOOK", String.valueOf(saved.getId()),
                "copies=+" + copies + " stock " + before + " -> " + after + (wasPending ? " auditCleared=true" : ""));
        out.put("found", true);
        out.put("book", toAdminDto(saved));
        return out;
    }

    /**
     * Shelf verification (Zero-Stock Master): staff scan a book on the rack (or tap it in the pending list) and
     * either add the copies they count (+1, +2, ...) or set the exact live count. Activates live stock, clears
     * "Seeded / Pending audit" and moves a sourceable title onto the shelf when copies are there.
     * Returns {found:true, book, before, after, wasPending} or {found:false, isbn}.
     */
    @Transactional
    public Map<String, Object> verifyShelf(SiteShelfVerifyRequest req) {
        if (req == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Scan a book or pick one to verify");
        Integer add = req.getAddCopies();
        Integer set = req.getSetCount();
        if ((add == null) == (set == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose copies to add or the exact count on the shelf");
        }
        if (add != null && (add < 1 || add > MAX_VERIFY_ADD)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Copies to add must be between 1 and " + MAX_VERIFY_ADD);
        }
        if (set != null && (set < 0 || set > MAX_STOCK)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Shelf count must be between 0 and " + MAX_STOCK);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        SiteBook b;
        if (req.getBookId() != null) {
            b = find(req.getBookId());
        } else {
            String isbn = SiteValidation.toIsbn13(req.getIsbn());
            if (isbn == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid ISBN-10 or ISBN-13");
            b = repository.findFirstByIsbn13(isbn).orElse(null);
            if (b == null) {
                out.put("found", false);
                out.put("isbn", isbn);
                return out;
            }
        }
        boolean wasPending = b.awaitingAudit();
        int before = b.trackedStock() ? b.stockCount() : 0;
        int after = add != null ? Math.min(before + add, MAX_STOCK) : set;
        Instant now = Instant.now();
        b.setStockTracked(true);
        b.setStockOnHand(after);
        if (b.getLowStockThreshold() == null) b.setLowStockThreshold(SiteBook.DEFAULT_LOW_STOCK_THRESHOLD);
        if (after > 0 && b.getShelfStatus() == SiteShelfStatus.CAN_SOURCE) {
            b.setShelfStatus(SiteShelfStatus.ON_SHELF);
            b.setShelfUpdatedAt(now);
        }
        b.setPendingAudit(false);
        b.setShelfVerifiedAt(now);
        b.setUpdatedAt(now);
        SiteBook saved = repository.save(b);
        auditService.record("SITE_BOOK_SHELF_VERIFIED", "SUCCESS", "SITE_BOOK", String.valueOf(saved.getId()),
                (add != null ? "mode=add copies=+" + add : "mode=set") + " stock " + before + " -> " + after
                        + " wasPending=" + wasPending);
        out.put("found", true);
        out.put("book", toAdminDto(saved));
        out.put("before", before);
        out.put("after", after);
        out.put("wasPending", wasPending);
        return out;
    }

    @Transactional
    public SiteBookDto create(SiteBookUpsertRequest req) {
        List<String> errors = validate(req, null);
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        Instant now = Instant.now();
        SiteBook b = SiteBook.builder().createdAt(now).build();
        apply(b, req, now);
        if (b.getStockTracked() == null) b.setStockTracked(false);
        if (b.getStockOnHand() == null) b.setStockOnHand(0);
        if (b.getLowStockThreshold() == null) b.setLowStockThreshold(SiteBook.DEFAULT_LOW_STOCK_THRESHOLD);
        b.setSlug(uniqueSlug(SiteValidation.trimToNull(req.getSlug()) != null ? req.getSlug() : b.getTitle(), null));
        SiteBook saved = repository.save(b);
        auditService.record("SITE_BOOK_CREATED", "SUCCESS", "SITE_BOOK", String.valueOf(saved.getId()),
                "slug=" + saved.getSlug() + " status=" + saved.getShelfStatus() + " " + stockSummary(saved));
        return toAdminDto(saved);
    }

    @Transactional
    public SiteBookDto update(Long id, SiteBookUpsertRequest req) {
        SiteBook b = find(id);
        List<String> errors = validate(req, b);
        if (!errors.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join("; ", errors));
        String stockBefore = stockSummary(b);
        Instant now = Instant.now();
        apply(b, req, now);
        String wantedSlug = SiteValidation.trimToNull(req.getSlug());
        if (wantedSlug != null && !SiteValidation.slugify(wantedSlug).equals(b.getSlug())) {
            b.setSlug(uniqueSlug(wantedSlug, b.getId()));
        }
        SiteBook saved = repository.save(b);
        auditService.record("SITE_BOOK_UPDATED", "SUCCESS", "SITE_BOOK", String.valueOf(saved.getId()),
                "slug=" + saved.getSlug() + " status=" + saved.getShelfStatus() + " active=" + saved.isActive());
        String stockAfter = stockSummary(saved);
        if (!Objects.equals(stockBefore, stockAfter) && saved.awaitingAudit() && req.getPendingAudit() == null) {
            // Anand typed a count for a seeded title: that is his shelf verification.
            saved.setPendingAudit(false);
            saved.setShelfVerifiedAt(now);
            saved = repository.save(saved);
            stockAfter = stockAfter + " auditCleared=true";
        }
        if (!Objects.equals(stockBefore, stockAfter)) {
            auditService.record("SITE_BOOK_STOCK_SET", "SUCCESS", "SITE_BOOK", String.valueOf(saved.getId()),
                    stockBefore + " -> " + stockAfter);
        }
        return toAdminDto(saved);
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
        return toAdminDto(saved);
    }

    /** Columns: title, author, isbn13 (or isbn; ISBN-10 accepted), genre, format, price, mrp, shelfStatus,
     *  shelfLocation, staffNote, featured (+ optional slug, coverImageUrl, demo, stock). Existing slug or ISBN → skipped.
     *  A non-empty {@code stock} column makes the book stock-tracked with that count. */
    @Transactional
    public BulkUploadResult bulkImport(MultipartFile file) {
        BulkUploadResult result = BulkUploadResult.builder().build();
        List<Map<String, String>> rows = spreadsheetParser.parse(file);
        int rowNum = 1;
        int stocked = 0;
        for (Map<String, String> row : rows) {
            rowNum++;
            try {
                SiteBookUpsertRequest req = new SiteBookUpsertRequest();
                req.setTitle(row.get("title"));
                req.setAuthor(row.get("author"));
                String isbnRaw = SiteValidation.trimToNull(row.get("isbn13"));
                if (isbnRaw == null) isbnRaw = SiteValidation.trimToNull(row.get("isbn"));
                req.setIsbn13(isbnRaw);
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
                String stockRaw = SiteValidation.trimToNull(row.get("stock"));
                if (stockRaw != null) {
                    Integer stock = SiteValidation.parseInt(stockRaw);
                    if (stock == null) {
                        result.addError(rowNum, "Stock must be a whole number from 0 to " + MAX_STOCK);
                        continue;
                    }
                    req.setStockTracked(true);
                    req.setStockOnHand(stock);
                }
                List<String> errors = validate(req, null);
                if (!errors.isEmpty()) {
                    result.addError(rowNum, String.join("; ", errors));
                    continue;
                }
                String slugBase = SiteValidation.trimToNull(req.getSlug()) != null ? req.getSlug() : req.getTitle();
                String isbn = SiteValidation.toIsbn13(req.getIsbn13());
                if (repository.existsBySlug(SiteValidation.slugify(slugBase))
                        || (isbn != null && repository.findFirstByIsbn13(isbn).isPresent())) {
                    result.setSkipped(result.getSkipped() + 1);
                    continue;
                }
                Instant now = Instant.now();
                SiteBook b = SiteBook.builder().createdAt(now).build();
                apply(b, req, now);
                if (b.getStockTracked() == null) b.setStockTracked(false);
                if (b.getStockOnHand() == null) b.setStockOnHand(0);
                if (b.getLowStockThreshold() == null) b.setLowStockThreshold(SiteBook.DEFAULT_LOW_STOCK_THRESHOLD);
                b.setSlug(uniqueSlug(slugBase, null));
                repository.save(b);
                if (b.trackedStock()) stocked++;
                result.setCreated(result.getCreated() + 1);
            } catch (IllegalArgumentException e) {
                result.addError(rowNum, e.getMessage());
            }
        }
        auditService.record("SITE_BOOK_BULK_IMPORT", "SUCCESS", "SITE_BOOK", null,
                "created=" + result.getCreated() + " skipped=" + result.getSkipped() + " failed=" + result.getFailed()
                        + " withStock=" + stocked);
        return result;
    }

    // ── Helpers ──

    /** Public shape: stockOnHand only when LOW, no threshold. */
    public SiteBookDto toDto(SiteBook b) {
        SiteBookDto dto = baseDto(b);
        if (!"LOW".equals(dto.getAvailability())) dto.setStockOnHand(null);
        dto.setLowStockThreshold(null);
        dto.setPendingAudit(null);
        dto.setShelfVerifiedAt(null);
        return dto;
    }

    /** Admin shape: full stock fields. */
    public SiteBookDto toAdminDto(SiteBook b) {
        return baseDto(b);
    }

    private SiteBookDto baseDto(SiteBook b) {
        String availability = b.availability();
        boolean low = "LOW".equals(availability);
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
                .orderable(b.isActive() && b.getShelfStatus() != SiteShelfStatus.OUT_OF_PRINT
                        && !"OUT".equals(availability))
                .workflowCode(b.getWorkflowCode())
                .stockTracked(b.trackedStock())
                .stockOnHand(b.stockCount())
                .lowStockThreshold(b.threshold())
                .availability(availability)
                .stockLeft(low ? b.stockCount() : null)
                .pendingAudit(b.awaitingAudit())
                .shelfVerifiedAt(b.getShelfVerifiedAt())
                .createdAt(b.getCreatedAt())
                .updatedAt(b.getUpdatedAt())
                .build();
    }

    private static String stockSummary(SiteBook b) {
        return "tracked=" + b.trackedStock() + " stock=" + b.stockCount() + " threshold=" + b.threshold();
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
        String isbnRaw = SiteValidation.trimToNull(r.getIsbn13());
        if (isbnRaw != null) {
            String isbn = SiteValidation.toIsbn13(isbnRaw);
            if (isbn == null) {
                errors.add("ISBN must be a valid ISBN-10 or ISBN-13");
            } else {
                repository.findFirstByIsbn13(isbn)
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
        if (r.getStockOnHand() != null && (r.getStockOnHand() < 0 || r.getStockOnHand() > MAX_STOCK)) {
            errors.add("Stock must be between 0 and " + MAX_STOCK);
        }
        if (r.getLowStockThreshold() != null && (r.getLowStockThreshold() < 0 || r.getLowStockThreshold() > MAX_THRESHOLD)) {
            errors.add("Low-stock threshold must be between 0 and " + MAX_THRESHOLD);
        }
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
        b.setIsbn13(SiteValidation.toIsbn13(r.getIsbn13()));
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
        if (r.getStockTracked() != null) b.setStockTracked(r.getStockTracked());
        if (r.getStockOnHand() != null) b.setStockOnHand(r.getStockOnHand());
        if (r.getLowStockThreshold() != null) b.setLowStockThreshold(r.getLowStockThreshold());
        if (r.getPendingAudit() != null) b.setPendingAudit(r.getPendingAudit());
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
}

