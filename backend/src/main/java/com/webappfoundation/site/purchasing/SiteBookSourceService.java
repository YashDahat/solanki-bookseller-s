package com.webappfoundation.site.purchasing;

import com.webappfoundation.dto.BulkUploadResult;
import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.service.SpreadsheetParser;
import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookRepository;
import com.webappfoundation.site.common.SiteShopHours;
import com.webappfoundation.site.common.SiteValidation;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * ISBN-to-publishers/distributors directory. Committed bills append or update a source per (supplier or
 * distributor, publisher) instead of overwriting one publisher string. At most one source per book is preferred;
 * its supplier is mirrored into the book's restock link, so the 9 PM restock engine routes the title there.
 * All admin writes are audited (no PII, no secrets).
 */
@Service
public class SiteBookSourceService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MAX_RATE = BigDecimal.valueOf(200000);

    static final Comparator<SiteBookSource> RECENT = Comparator
            .comparing(SiteBookSource::getLastInvoiceDate, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(SiteBookSource::getUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder()));

    static final Comparator<SiteBookSource> ORDER = Comparator
            .comparing(SiteBookSource::getBookId)
            .thenComparing((SiteBookSource s) -> !s.isPreferred())
            .thenComparing(RECENT);

    private final SiteBookSourceRepository repository;
    private final SiteSupplierService supplierService;
    private final SiteSupplierRepository supplierRepository;
    private final SiteBookSupplierRepository linkRepository;
    private final SiteBookRepository bookRepository;
    private final AuditService auditService;
    private final SpreadsheetParser spreadsheetParser;

    public SiteBookSourceService(SiteBookSourceRepository repository, SiteSupplierService supplierService,
                                 SiteSupplierRepository supplierRepository, SiteBookSupplierRepository linkRepository,
                                 SiteBookRepository bookRepository, AuditService auditService,
                                 SpreadsheetParser spreadsheetParser) {
        this.repository = repository;
        this.supplierService = supplierService;
        this.supplierRepository = supplierRepository;
        this.linkRepository = linkRepository;
        this.bookRepository = bookRepository;
        this.auditService = auditService;
        this.spreadsheetParser = spreadsheetParser;
    }

    // ── Reads ──

    public List<SiteBookSourceDto> list(Long bookId) {
        List<SiteBookSource> rows = bookId == null ? repository.findAll() : repository.findByBookId(bookId);
        Map<Long, String> names = supplierNames();
        return rows.stream().sorted(ORDER).map(s -> toDto(s, names)).toList();
    }

    /** bookId → its sources (preferred first, then most recent). */
    public Map<Long, List<SiteBookSource>> byBook(Collection<Long> bookIds) {
        if (bookIds == null || bookIds.isEmpty()) return Map.of();
        return repository.findByBookIdIn(bookIds).stream().sorted(ORDER)
                .collect(Collectors.groupingBy(SiteBookSource::getBookId, LinkedHashMap::new, Collectors.toList()));
    }

    /** bookId → supplierId of its preferred source (only sources mapped to a supplier record). */
    public Map<Long, Long> preferredSupplierMap() {
        Map<Long, Long> out = new HashMap<>();
        for (SiteBookSource s : repository.findByPreferredTrue()) {
            if (s.getSupplierId() != null) out.put(s.getBookId(), s.getSupplierId());
        }
        return out;
    }

    public Map<Long, String> supplierNames() {
        Map<Long, String> out = new HashMap<>();
        for (SiteSupplier s : supplierRepository.findAll()) out.put(s.getId(), s.getSupplierName());
        return out;
    }

    // ── Bill intake ──

    /**
     * Called for every line of a committed bill: append or update this book's source for the bill's
     * supplier/distributor + the line's publisher (or the bill header's publisher). The first source a book gets
     * becomes its preferred one; an existing preferred source is never displaced by a new bill.
     * Not audited per line (the bill commit is audited). Returns null when the bill names no source at all.
     */
    @Transactional
    public SiteBookSource recordFromInvoice(Long bookId, String isbn13, SitePurchaseInvoice inv, SitePurchaseInvoiceLine line) {
        Long supplierId = inv.getSupplierId();
        String distributor = clean(inv.getDistributorName(), 120);
        if (supplierId == null && distributor != null) {
            supplierId = supplierRepository.findFirstBySupplierNameIgnoreCase(distributor).map(SiteSupplier::getId).orElse(null);
        }
        String publisher = clean(line.getPublisher(), 120);
        if (publisher == null) publisher = clean(inv.getPublisherName(), 120);
        if (supplierId == null && distributor == null && publisher == null) return null;
        if (distributor == null && supplierId != null) {
            SiteSupplier sup = supplierService.findOrNull(supplierId);
            distributor = sup == null ? null : sup.getSupplierName();
        }

        Instant now = Instant.now();
        String key = key(supplierId, distributor, publisher);
        SiteBookSource s = repository.findFirstByBookIdAndSourceKey(bookId, key).orElse(null);
        boolean fresh = s == null;
        if (fresh) {
            s = SiteBookSource.builder().bookId(bookId).sourceKey(key).createdAt(now).build();
        }
        s.setIsbn13(isbn13);
        s.setSupplierId(supplierId);
        s.setDistributorName(distributor);
        s.setPublisherName(publisher);
        s.setBillCount(s.getBillCount() + 1);
        s.setCopiesBought(s.getCopiesBought() + (line.getQuantity() == null ? 0 : line.getQuantity()));
        LocalDate billDate = inv.getBillDate() != null ? inv.getBillDate() : SiteShopHours.today();
        if (s.getLastInvoiceDate() == null || !billDate.isBefore(s.getLastInvoiceDate())) {
            s.setLastInvoiceDate(billDate);
            s.setLastInvoiceId(inv.getId());
            s.setLastInvoiceNo(inv.getBillNumber());
            BigDecimal rate = unitRate(line);
            if (rate != null) s.setLastUnitRate(rate);
            if (line.getDiscountPercent() != null) s.setLastDiscountPercent(line.getDiscountPercent());
            if (line.getMrpRupees() != null) s.setLastMrpRupees(line.getMrpRupees());
        }
        s.setUpdatedAt(now);
        SiteBookSource saved = repository.save(s);
        if (fresh) ensurePreferred(bookId);
        return saved;
    }

    /** Net purchase rate per copy: printed unit rate, else net ÷ qty, else MRP less discount. */
    static BigDecimal unitRate(SitePurchaseInvoiceLine l) {
        if (l.getUnitNetRate() != null && l.getUnitNetRate().signum() >= 0) return l.getUnitNetRate().setScale(2, RoundingMode.HALF_UP);
        int q = l.getQuantity() == null ? 0 : l.getQuantity();
        if (l.getNetValue() != null && q > 0) return l.getNetValue().divide(BigDecimal.valueOf(q), 2, RoundingMode.HALF_UP);
        if (l.getMrpRupees() != null && l.getDiscountPercent() != null) {
            return BigDecimal.valueOf(l.getMrpRupees())
                    .multiply(HUNDRED.subtract(l.getDiscountPercent()))
                    .divide(HUNDRED, 2, RoundingMode.HALF_UP);
        }
        return null;
    }

    // ── Admin writes ──

    @Transactional
    public SiteBookSourceDto create(SiteBookSourceRequest req) {
        if (req == null) throw bad("Source details are required");
        SiteBook book = resolveBook(req);
        Parsed p = validate(req);
        String key = key(p.supplierId(), p.distributor(), p.publisher());
        if (repository.findFirstByBookIdAndSourceKey(book.getId(), key).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This publisher and distributor are already listed for the book");
        }
        Instant now = Instant.now();
        SiteBookSource s = SiteBookSource.builder().bookId(book.getId()).sourceKey(key).createdAt(now).build();
        apply(s, book, p, now);
        SiteBookSource saved = repository.save(s);
        if (Boolean.TRUE.equals(req.getPreferred())) makePreferred(saved);
        else ensurePreferred(book.getId());
        auditService.record("SITE_BOOK_SOURCE_CREATED", "SUCCESS", "SITE_BOOK_SOURCE", String.valueOf(saved.getId()),
                "book=" + book.getId() + " supplier=" + saved.getSupplierId());
        return toDto(find(saved.getId()), supplierNames());
    }

    @Transactional
    public SiteBookSourceDto update(Long id, SiteBookSourceRequest req) {
        if (req == null) throw bad("Source details are required");
        SiteBookSource s = find(id);
        SiteBook book = bookRepository.findById(s.getBookId())
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + s.getBookId()));
        Parsed p = validate(req);
        String key = key(p.supplierId(), p.distributor(), p.publisher());
        boolean clash = repository.findFirstByBookIdAndSourceKey(book.getId(), key)
                .filter(o -> !o.getId().equals(id)).isPresent();
        if (clash) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This publisher and distributor are already listed for the book");
        }
        s.setSourceKey(key);
        apply(s, book, p, Instant.now());
        SiteBookSource saved = repository.save(s);
        if (Boolean.TRUE.equals(req.getPreferred())) makePreferred(saved);
        else if (saved.isPreferred() && saved.getSupplierId() != null) supplierService.link(saved.getBookId(), saved.getSupplierId());
        auditService.record("SITE_BOOK_SOURCE_UPDATED", "SUCCESS", "SITE_BOOK_SOURCE", String.valueOf(id),
                "book=" + saved.getBookId() + " supplier=" + saved.getSupplierId());
        return toDto(find(id), supplierNames());
    }

    @Transactional
    public SiteBookSourceDto prefer(Long id) {
        SiteBookSource s = find(id);
        makePreferred(s);
        auditService.record("SITE_BOOK_SOURCE_PREFERRED", "SUCCESS", "SITE_BOOK_SOURCE", String.valueOf(id),
                "book=" + s.getBookId() + " supplier=" + s.getSupplierId());
        return toDto(find(id), supplierNames());
    }

    @Transactional
    public void delete(Long id) {
        SiteBookSource s = find(id);
        Long bookId = s.getBookId();
        boolean wasPreferred = s.isPreferred();
        repository.delete(s);
        repository.flush();
        if (wasPreferred) pickPreferred(bookId, false);
        auditService.record("SITE_BOOK_SOURCE_DELETED", "SUCCESS", "SITE_BOOK_SOURCE", String.valueOf(id),
                "book=" + bookId + " wasPreferred=" + wasPreferred);
    }

    /**
     * Make sure the book has a source for this supplier (created from the supplier record if missing), and
     * optionally make it preferred. Used when a supplier is picked by hand (stock matrix, restock switch).
     */
    @Transactional
    public SiteBookSource ensureForSupplier(Long bookId, Long supplierId, boolean makePreferred) {
        SiteSupplier sup = supplierService.find(supplierId);
        SiteBookSource s = repository.findByBookId(bookId).stream()
                .filter(x -> supplierId.equals(x.getSupplierId()))
                .sorted(ORDER).findFirst().orElse(null);
        if (s == null) s = createForSupplier(bookId, sup);
        if (makePreferred) makePreferred(s);
        else ensurePreferred(bookId);
        return s;
    }

    /** Books unlinked from their supplier by hand: no preferred source any more, so restock lists them as unassigned. */
    @Transactional
    public void clearPreferred(Collection<Long> bookIds) {
        if (bookIds == null || bookIds.isEmpty()) return;
        for (SiteBookSource s : repository.findByBookIdIn(bookIds)) {
            if (s.isPreferred()) {
                s.setPreferred(false);
                s.setUpdatedAt(Instant.now());
                repository.save(s);
            }
        }
    }

    /**
     * A supplier record is being deleted: keep its history as plain distributor-name sources (merging into an
     * existing row with the same distributor + publisher), and drop the preferred flag so routing falls back.
     */
    @Transactional
    public int detachSupplier(Long supplierId) {
        List<SiteBookSource> rows = repository.findBySupplierId(supplierId);
        Set<Long> books = new HashSet<>();
        for (SiteBookSource s : rows) {
            String key = key(null, s.getDistributorName(), s.getPublisherName());
            SiteBookSource twin = repository.findFirstByBookIdAndSourceKey(s.getBookId(), key).orElse(null);
            if (twin != null && !twin.getId().equals(s.getId())) {
                twin.setBillCount(twin.getBillCount() + s.getBillCount());
                twin.setCopiesBought(twin.getCopiesBought() + s.getCopiesBought());
                repository.save(twin);
                repository.delete(s);
            } else {
                s.setSupplierId(null);
                s.setSourceKey(key);
                s.setPreferred(false);
                s.setUpdatedAt(Instant.now());
                repository.save(s);
            }
            books.add(s.getBookId());
        }
        repository.flush();
        clearPreferred(books);
        if (!rows.isEmpty()) {
            auditService.record("SITE_BOOK_SOURCE_DETACHED", "SUCCESS", "SITE_SUPPLIER", String.valueOf(supplierId),
                    "sources=" + rows.size() + " books=" + books.size());
        }
        return rows.size();
    }

    /**
     * Columns: isbn (or isbn13), supplier (supplier name, optional), distributor, publisher, lastInvoiceDate,
     * rate (or unitRate), discount, preferred. A row whose publisher + distributor is already listed updates it
     * (counted as skipped).
     */
    @Transactional
    public BulkUploadResult bulkImport(MultipartFile file) {
        BulkUploadResult result = BulkUploadResult.builder().build();
        List<Map<String, String>> rows = spreadsheetParser.parse(file);
        int rowNum = 1;
        int updated = 0;
        for (Map<String, String> row : rows) {
            rowNum++;
            try {
                SiteBookSourceRequest req = new SiteBookSourceRequest();
                req.setIsbn13(first(row, "isbn", "isbn13"));
                String supplierName = first(row, "supplier", "suppliername");
                if (supplierName != null) {
                    SiteSupplier sup = supplierRepository.findFirstBySupplierNameIgnoreCase(supplierName).orElse(null);
                    if (sup == null) {
                        result.addError(rowNum, "Unknown supplier: " + truncate(supplierName, 60));
                        continue;
                    }
                    req.setSupplierId(sup.getId());
                }
                req.setDistributorName(first(row, "distributor", "distributorname"));
                req.setPublisherName(first(row, "publisher", "publishername"));
                req.setLastInvoiceDate(first(row, "lastinvoicedate", "invoicedate", "date"));
                req.setLastUnitRate(decimal(first(row, "rate", "unitrate", "lastunitrate")));
                req.setLastDiscountPercent(decimal(first(row, "discount", "discountpercent")));
                req.setPreferred(SiteValidation.parseBool(row.get("preferred"), false));
                SiteBook book = resolveBook(req);
                Parsed p = validate(req);
                String key = key(p.supplierId(), p.distributor(), p.publisher());
                SiteBookSource existing = repository.findFirstByBookIdAndSourceKey(book.getId(), key).orElse(null);
                Instant now = Instant.now();
                SiteBookSource s = existing != null ? existing
                        : SiteBookSource.builder().bookId(book.getId()).sourceKey(key).createdAt(now).build();
                apply(s, book, p, now);
                SiteBookSource saved = repository.save(s);
                if (Boolean.TRUE.equals(req.getPreferred())) makePreferred(saved);
                else ensurePreferred(book.getId());
                if (existing == null) result.setCreated(result.getCreated() + 1);
                else updated++;
            } catch (ResponseStatusException e) {
                result.addError(rowNum, e.getReason() == null ? "Invalid row" : e.getReason());
            } catch (ResourceNotFoundException e) {
                result.addError(rowNum, e.getMessage());
            }
        }
        result.setSkipped(updated);
        auditService.record("SITE_BOOK_SOURCE_BULK_IMPORT", "SUCCESS", "SITE_BOOK_SOURCE", null,
                "created=" + result.getCreated() + " updated=" + updated + " failed=" + result.getFailed());
        return result;
    }

    // ── Preferred handling ──

    /** Make this the book's only preferred source and route restock to its supplier. */
    @Transactional
    public void makePreferred(SiteBookSource target) {
        for (SiteBookSource s : repository.findByBookId(target.getBookId())) {
            boolean want = s.getId().equals(target.getId());
            if (s.isPreferred() != want) {
                s.setPreferred(want);
                repository.save(s);
            }
        }
        target.setPreferred(true);
        if (target.getSupplierId() != null) supplierService.link(target.getBookId(), target.getSupplierId());
    }

    /**
     * Settle on exactly one preferred source when the book has sources: keep a single existing preferred one;
     * otherwise honour the book's current restock supplier (creating its source if the book was linked before the
     * directory existed), else the most recently bought-from source.
     */
    @Transactional
    public void ensurePreferred(Long bookId) {
        pickPreferred(bookId, true);
    }

    private void pickPreferred(Long bookId, boolean honourLink) {
        List<SiteBookSource> all = repository.findByBookId(bookId);
        if (all.isEmpty()) return;
        List<SiteBookSource> preferred = all.stream().filter(SiteBookSource::isPreferred).toList();
        if (preferred.size() == 1) return;
        Long linked = honourLink ? linkRepository.findFirstByBookId(bookId).map(SiteBookSupplier::getSupplierId).orElse(null) : null;
        List<SiteBookSource> pool = preferred.isEmpty() ? all : preferred;
        SiteBookSource pick = pool.stream().filter(s -> linked != null && linked.equals(s.getSupplierId())).findFirst().orElse(null);
        if (pick == null && linked != null && preferred.isEmpty()) {
            SiteSupplier sup = supplierService.findOrNull(linked);
            if (sup != null) pick = createForSupplier(bookId, sup);
        }
        if (pick == null) pick = pool.stream().sorted(RECENT).findFirst().orElse(pool.get(0));
        makePreferred(pick);
    }

    // ── Helpers ──

    private SiteBookSource createForSupplier(Long bookId, SiteSupplier sup) {
        SiteBook book = bookRepository.findById(bookId)
                .orElseThrow(() -> new ResourceNotFoundException("Book not found: " + bookId));
        String key = key(sup.getId(), sup.getSupplierName(), null);
        SiteBookSource existing = repository.findFirstByBookIdAndSourceKey(bookId, key).orElse(null);
        if (existing != null) return existing;
        Instant now = Instant.now();
        return repository.save(SiteBookSource.builder()
                .bookId(bookId).isbn13(book.getIsbn13()).supplierId(sup.getId())
                .distributorName(sup.getSupplierName()).sourceKey(key)
                .createdAt(now).updatedAt(now).build());
    }

    /** Dedup key: supplier id (or distributor name) + publisher, lower-cased and squeezed. */
    static String key(Long supplierId, String distributor, String publisher) {
        String d = supplierId != null ? "s:" + supplierId : "d:" + norm(distributor);
        String k = d + "|p:" + norm(publisher);
        return k.length() > 260 ? k.substring(0, 260) : k;
    }

    private static String norm(String v) {
        if (v == null) return "";
        return v.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private record Parsed(Long supplierId, String distributor, String publisher, LocalDate date, BigDecimal rate,
                          BigDecimal discount) {
    }

    private Parsed validate(SiteBookSourceRequest r) {
        List<String> errors = new ArrayList<>();
        Long supplierId = r.getSupplierId();
        SiteSupplier sup = null;
        if (supplierId != null) {
            sup = supplierRepository.findById(supplierId).orElse(null);
            if (sup == null) errors.add("Supplier not found");
        }
        String distributor = SiteValidation.trimToNull(r.getDistributorName());
        String publisher = SiteValidation.trimToNull(r.getPublisherName());
        if (distributor != null && distributor.length() > 120) errors.add("Distributor name max 120 characters");
        if (publisher != null && publisher.length() > 120) errors.add("Publisher name max 120 characters");
        if (supplierId == null && distributor == null) errors.add("Choose a supplier or type the distributor's name");
        LocalDate date = null;
        String rawDate = SiteValidation.trimToNull(r.getLastInvoiceDate());
        if (rawDate != null) {
            try {
                date = LocalDate.parse(rawDate);
                if (date.isAfter(LocalDate.now().plusDays(1))) errors.add("Last bill date cannot be in the future");
            } catch (DateTimeParseException e) {
                errors.add("Last bill date must be YYYY-MM-DD");
            }
        }
        BigDecimal rate = r.getLastUnitRate();
        if (rate != null && (rate.signum() < 0 || rate.compareTo(MAX_RATE) > 0)) errors.add("Rate per copy must be ₹0 to ₹2,00,000");
        BigDecimal disc = r.getLastDiscountPercent();
        if (disc != null && (disc.signum() < 0 || disc.compareTo(HUNDRED) > 0)) errors.add("Discount must be 0 to 100 percent");
        if (!errors.isEmpty()) throw bad(String.join("; ", errors));
        if (distributor == null && sup != null) distributor = sup.getSupplierName();
        return new Parsed(supplierId, distributor, publisher, date,
                rate == null ? null : rate.setScale(2, RoundingMode.HALF_UP),
                disc == null ? null : disc.setScale(2, RoundingMode.HALF_UP));
    }

    private void apply(SiteBookSource s, SiteBook book, Parsed p, Instant now) {
        s.setIsbn13(book.getIsbn13());
        s.setSupplierId(p.supplierId());
        s.setDistributorName(p.distributor());
        s.setPublisherName(p.publisher());
        if (p.date() != null) s.setLastInvoiceDate(p.date());
        if (p.rate() != null) s.setLastUnitRate(p.rate());
        if (p.discount() != null) s.setLastDiscountPercent(p.discount());
        s.setUpdatedAt(now);
    }

    private SiteBook resolveBook(SiteBookSourceRequest r) {
        if (r.getBookId() != null) {
            return bookRepository.findById(r.getBookId()).orElseThrow(() -> bad("Book not found"));
        }
        String isbn = SiteValidation.toIsbn13(r.getIsbn13());
        if (isbn == null) throw bad("A valid ISBN is required");
        return bookRepository.findFirstByIsbn13(isbn).orElseThrow(() -> bad("No book with ISBN " + isbn + " in the catalogue"));
    }

    private SiteBookSource find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Book source not found: " + id));
    }

    SiteBookSourceDto toDto(SiteBookSource s, Map<Long, String> supplierNames) {
        return SiteBookSourceDto.builder()
                .id(s.getId()).bookId(s.getBookId()).isbn13(s.getIsbn13())
                .supplierId(s.getSupplierId())
                .supplierName(s.getSupplierId() == null ? null : supplierNames.get(s.getSupplierId()))
                .distributorName(s.getDistributorName()).publisherName(s.getPublisherName())
                .lastInvoiceId(s.getLastInvoiceId()).lastInvoiceNo(s.getLastInvoiceNo())
                .lastInvoiceDate(s.getLastInvoiceDate()).lastUnitRate(s.getLastUnitRate())
                .lastDiscountPercent(s.getLastDiscountPercent()).lastMrpRupees(s.getLastMrpRupees())
                .billCount(s.getBillCount()).copiesBought(s.getCopiesBought())
                .preferred(s.isPreferred()).demo(s.isDemo()).updatedAt(s.getUpdatedAt())
                .build();
    }

    private static String clean(String v, int max) {
        return truncate(SiteValidation.trimToNull(v), max);
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private static String first(Map<String, String> row, String... keys) {
        for (String k : keys) {
            String v = SiteValidation.trimToNull(row.get(k));
            if (v != null) return v;
        }
        return null;
    }

    private static BigDecimal decimal(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("[^0-9.\\-]", "");
        if (s.isEmpty()) return null;
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            throw bad("Not a number: " + truncate(raw, 20));
        }
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }
}
