package com.webappfoundation.site.purchasing;

import com.webappfoundation.dto.BulkUploadResult;
import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.service.SpreadsheetParser;
import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookDto;
import com.webappfoundation.site.books.SiteBookFormat;
import com.webappfoundation.site.books.SiteBookGenre;
import com.webappfoundation.site.books.SiteBookRepository;
import com.webappfoundation.site.books.SiteBookService;
import com.webappfoundation.site.books.SiteBookUpsertRequest;
import com.webappfoundation.site.books.SiteShelfStatus;
import com.webappfoundation.site.books.SiteStockReceiveRequest;
import com.webappfoundation.site.common.SiteValidation;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Batch bill intake: a distributor bill is captured as a DRAFT (from pasted/scanned text, a spreadsheet or
 * barcode scans), verified line by line, then COMMITTED in one tap — existing ISBNs get copies added through
 * {@link SiteBookService#receive}, new ISBNs become stock-tracked books. All writes audited (no PII).
 */
@Service
public class SitePurchaseInvoiceService {

    private static final int MAX_LINES = 300;
    private static final int MAX_QTY = 500;
    private static final Set<String> SOURCES = Set.of("PHOTO", "PDF", "SPREADSHEET", "TEXT", "SCAN");

    private final SitePurchaseInvoiceRepository repository;
    private final SitePurchaseInvoiceLineRepository lineRepository;
    private final SiteBookRepository bookRepository;
    private final SiteBookService bookService;
    private final SiteSupplierService supplierService;
    private final SiteBookSupplierRepository bookSupplierRepository;
    private final AuditService auditService;
    private final SpreadsheetParser spreadsheetParser;

    public SitePurchaseInvoiceService(SitePurchaseInvoiceRepository repository,
                                      SitePurchaseInvoiceLineRepository lineRepository,
                                      SiteBookRepository bookRepository, SiteBookService bookService,
                                      SiteSupplierService supplierService,
                                      SiteBookSupplierRepository bookSupplierRepository,
                                      AuditService auditService, SpreadsheetParser spreadsheetParser) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.bookRepository = bookRepository;
        this.bookService = bookService;
        this.supplierService = supplierService;
        this.bookSupplierRepository = bookSupplierRepository;
        this.auditService = auditService;
        this.spreadsheetParser = spreadsheetParser;
    }

    public List<SitePurchaseInvoiceDto> list() {
        List<SitePurchaseInvoice> all = repository.findAllByOrderByCreatedAtDesc();
        Map<Long, List<SitePurchaseInvoiceLine>> lines = all.isEmpty() ? Map.of()
                : lineRepository.findByInvoiceIdIn(all.stream().map(SitePurchaseInvoice::getId).toList()).stream()
                .collect(Collectors.groupingBy(SitePurchaseInvoiceLine::getInvoiceId));
        return all.stream().map(i -> toDto(i, lines.getOrDefault(i.getId(), List.of()), false)).toList();
    }

    public SitePurchaseInvoiceDto get(Long id) {
        SitePurchaseInvoice inv = find(id);
        return toDto(inv, lineRepository.findByInvoiceIdOrderByLineNoAsc(id), true);
    }

    public long draftCount() {
        return repository.countByStatus(SitePurchaseInvoiceStatus.DRAFT);
    }

    @Transactional
    public SitePurchaseInvoiceDto create(Integer userId, SitePurchaseInvoiceRequest req) {
        List<SitePurchaseInvoiceLine> lines = draftLines(req);
        Instant now = Instant.now();
        SitePurchaseInvoice inv = SitePurchaseInvoice.builder()
                .status(SitePurchaseInvoiceStatus.DRAFT).createdAt(now).createdByUserId(userId).build();
        applyHeader(inv, req, now);
        SitePurchaseInvoice saved = repository.save(inv);
        for (SitePurchaseInvoiceLine l : lines) l.setInvoiceId(saved.getId());
        List<SitePurchaseInvoiceLine> savedLines = lineRepository.saveAll(lines);
        auditService.record("SITE_PURCHASE_INVOICE_DRAFTED", "SUCCESS", "SITE_PURCHASE_INVOICE",
                String.valueOf(saved.getId()), "source=" + saved.getSourceType() + " lines=" + savedLines.size());
        return toDto(saved, savedLines, true);
    }

    @Transactional
    public SitePurchaseInvoiceDto update(Long id, SitePurchaseInvoiceRequest req) {
        SitePurchaseInvoice inv = requireDraft(id);
        List<SitePurchaseInvoiceLine> lines = draftLines(req);
        applyHeader(inv, req, Instant.now());
        SitePurchaseInvoice saved = repository.save(inv);
        lineRepository.deleteAll(lineRepository.findByInvoiceIdOrderByLineNoAsc(id));
        for (SitePurchaseInvoiceLine l : lines) l.setInvoiceId(id);
        List<SitePurchaseInvoiceLine> savedLines = lineRepository.saveAll(lines);
        auditService.record("SITE_PURCHASE_INVOICE_UPDATED", "SUCCESS", "SITE_PURCHASE_INVOICE", String.valueOf(id),
                "lines=" + savedLines.size());
        return toDto(saved, savedLines, true);
    }

    @Transactional
    public SitePurchaseInvoiceDto discard(Long id) {
        SitePurchaseInvoice inv = requireDraft(id);
        inv.setStatus(SitePurchaseInvoiceStatus.DISCARDED);
        inv.setUpdatedAt(Instant.now());
        SitePurchaseInvoice saved = repository.save(inv);
        auditService.record("SITE_PURCHASE_INVOICE_DISCARDED", "SUCCESS", "SITE_PURCHASE_INVOICE", String.valueOf(id), null);
        return toDto(saved, lineRepository.findByInvoiceIdOrderByLineNoAsc(id), true);
    }

    /** One-tap stock commit: all lines or nothing. */
    @Transactional
    public SitePurchaseInvoiceDto commit(Long id) {
        SitePurchaseInvoice inv = requireDraft(id);
        List<SitePurchaseInvoiceLine> lines = lineRepository.findByInvoiceIdOrderByLineNoAsc(id);
        if (lines.isEmpty()) throw bad("This bill has no lines to add");
        List<String> errors = new ArrayList<>();
        for (SitePurchaseInvoiceLine l : lines) {
            String isbn = SiteValidation.toIsbn13(l.getIsbn13());
            String tag = "Line " + l.getLineNo() + ": ";
            if (isbn == null) {
                errors.add(tag + "needs a valid ISBN");
                continue;
            }
            if (l.getQuantity() == null || l.getQuantity() < 1 || l.getQuantity() > MAX_QTY) {
                errors.add(tag + "quantity must be 1-" + MAX_QTY);
            }
            if (bookRepository.findFirstByIsbn13(isbn).isEmpty()) {
                if (SiteValidation.length(l.getTitle()) < 1) errors.add(tag + "new book needs a title");
                if (SiteValidation.length(l.getAuthor()) < 1) errors.add(tag + "new book needs an author");
                if (l.getMrpRupees() == null || l.getMrpRupees() < 1 || l.getMrpRupees() > 200000) {
                    errors.add(tag + "new book needs an MRP between ₹1 and ₹2,00,000");
                }
            }
        }
        if (!errors.isEmpty()) throw bad(String.join("; ", errors.stream().limit(12).toList()));

        int added = 0;
        int created = 0;
        int copies = 0;
        for (SitePurchaseInvoiceLine l : lines) {
            String isbn = SiteValidation.toIsbn13(l.getIsbn13());
            SiteBook existing = bookRepository.findFirstByIsbn13(isbn).orElse(null);
            Long bookId;
            if (existing != null) {
                Map<String, Object> r = bookService.receive(new SiteStockReceiveRequest(isbn, l.getQuantity()));
                SiteBookDto b = (SiteBookDto) r.get("book");
                bookId = b == null ? existing.getId() : b.getId();
                l.setCommitResult("ADDED");
                added++;
            } else {
                SiteBookUpsertRequest nb = new SiteBookUpsertRequest();
                nb.setTitle(l.getTitle().trim());
                nb.setAuthor(l.getAuthor().trim());
                nb.setIsbn13(isbn);
                nb.setGenre(parseGenre(l.getGenreCode()));
                nb.setFormat(SiteBookFormat.PAPERBACK);
                nb.setPriceRupees(l.getMrpRupees());
                nb.setMrpRupees(l.getMrpRupees());
                nb.setShelfStatus(SiteShelfStatus.ON_SHELF);
                nb.setCoverImageUrl(SiteValidation.trimToNull(l.getCoverImageUrl()));
                nb.setActive(true);
                nb.setFeatured(false);
                nb.setDemo(false);
                nb.setStockTracked(true);
                nb.setStockOnHand(l.getQuantity());
                nb.setLowStockThreshold(SiteBook.DEFAULT_LOW_STOCK_THRESHOLD);
                bookId = bookService.create(nb).getId();
                l.setCommitResult("CREATED");
                created++;
            }
            l.setBookId(bookId);
            copies += l.getQuantity();
            if (inv.getSupplierId() != null && bookSupplierRepository.findFirstByBookId(bookId).isEmpty()) {
                supplierService.link(bookId, inv.getSupplierId());
            }
        }
        lineRepository.saveAll(lines);
        Instant now = Instant.now();
        inv.setStatus(SitePurchaseInvoiceStatus.COMMITTED);
        inv.setCommittedAt(now);
        inv.setUpdatedAt(now);
        SitePurchaseInvoice saved = repository.save(inv);
        auditService.record("SITE_PURCHASE_INVOICE_COMMITTED", "SUCCESS", "SITE_PURCHASE_INVOICE", String.valueOf(id),
                "lines=" + lines.size() + " copies=" + copies + " addedTo=" + added + " newBooks=" + created);
        return toDto(saved, lines, true);
    }

    /**
     * Columns: isbn (or isbn13), title, author, quantity (or qty), mrp, hsn, genre. Every valid row goes into ONE new
     * DRAFT bill for verification on the desk (nothing touches stock until it is committed).
     */
    @Transactional
    public BulkUploadResult bulkImport(Integer userId, MultipartFile file) {
        BulkUploadResult result = BulkUploadResult.builder().build();
        List<Map<String, String>> rows = spreadsheetParser.parse(file);
        List<SitePurchaseInvoiceLineInput> inputs = new ArrayList<>();
        int rowNum = 1;
        for (Map<String, String> row : rows) {
            rowNum++;
            SitePurchaseInvoiceLineInput in = new SitePurchaseInvoiceLineInput();
            in.setIsbn(first(row, "isbn", "isbn13"));
            in.setTitle(row.get("title"));
            in.setAuthor(row.get("author"));
            in.setHsnCode(first(row, "hsn", "hsncode"));
            in.setGenre(row.get("genre"));
            String qtyRaw = first(row, "quantity", "qty");
            in.setQuantity(qtyRaw == null ? null : SiteValidation.parseInt(qtyRaw));
            String mrpRaw = first(row, "mrp", "mrprupees");
            in.setMrpRupees(mrpRaw == null ? null : SiteValidation.parseInt(mrpRaw));
            String err = lineError(in);
            if (err != null) {
                result.addError(rowNum, err);
                continue;
            }
            if (inputs.size() >= MAX_LINES) {
                result.addError(rowNum, "At most " + MAX_LINES + " lines per bill");
                continue;
            }
            inputs.add(in);
        }
        if (!inputs.isEmpty()) {
            SitePurchaseInvoiceRequest req = new SitePurchaseInvoiceRequest();
            req.setSourceType("SPREADSHEET");
            req.setNotes("Imported from " + (file.getOriginalFilename() == null ? "a spreadsheet" : truncate(file.getOriginalFilename(), 120)));
            req.setLines(inputs);
            create(userId, req);
            result.setCreated(inputs.size());
        }
        return result;
    }

    // ── Helpers ──

    private List<SitePurchaseInvoiceLine> draftLines(SitePurchaseInvoiceRequest req) {
        if (req == null) throw bad("Bill details are required");
        List<SitePurchaseInvoiceLineInput> in = req.getLines() == null ? List.of() : req.getLines();
        if (in.isEmpty()) throw bad("Add at least one line");
        if (in.size() > MAX_LINES) throw bad("At most " + MAX_LINES + " lines per bill");
        List<String> errors = new ArrayList<>();
        List<SitePurchaseInvoiceLine> out = new ArrayList<>();
        int n = 0;
        for (SitePurchaseInvoiceLineInput l : in) {
            n++;
            String err = l == null ? "line is empty" : lineError(l);
            if (err != null) {
                errors.add("Line " + n + ": " + err);
                continue;
            }
            String digits = SiteValidation.trimToNull(l.getIsbn()) == null ? null
                    : l.getIsbn().replaceAll("[\\s\\-]", "").toUpperCase(Locale.ROOT);
            String isbn = digits == null ? null : SiteValidation.toIsbn13(digits);
            out.add(SitePurchaseInvoiceLine.builder()
                    .lineNo(n)
                    .isbn13(isbn != null ? isbn : (digits == null ? null : truncate(digits, 13)))
                    .hsnCode(truncate(SiteValidation.trimToNull(l.getHsnCode()), 12))
                    .title(truncate(SiteValidation.trimToNull(l.getTitle()), 200))
                    .author(truncate(SiteValidation.trimToNull(l.getAuthor()), 120))
                    .quantity(l.getQuantity())
                    .mrpRupees(l.getMrpRupees())
                    .genreCode(parseGenre(l.getGenre()).name())
                    .coverImageUrl(truncate(SiteValidation.trimToNull(l.getCoverImageUrl()), 500))
                    .build());
        }
        if (!errors.isEmpty()) throw bad(String.join("; ", errors.stream().limit(12).toList()));
        if (req.getSupplierId() != null) supplierService.find(req.getSupplierId());
        return out;
    }

    /** Draft-level check: lenient (fix the rest on the desk), strict checks run on commit. */
    private static String lineError(SitePurchaseInvoiceLineInput l) {
        if (SiteValidation.trimToNull(l.getIsbn()) == null && SiteValidation.trimToNull(l.getTitle()) == null) {
            return "needs an ISBN or a title";
        }
        if (l.getQuantity() == null || l.getQuantity() < 1 || l.getQuantity() > MAX_QTY) {
            return "quantity must be 1-" + MAX_QTY;
        }
        if (l.getMrpRupees() != null && (l.getMrpRupees() < 0 || l.getMrpRupees() > 200000)) {
            return "MRP must be between ₹0 and ₹2,00,000";
        }
        return null;
    }

    private void applyHeader(SitePurchaseInvoice inv, SitePurchaseInvoiceRequest req, Instant now) {
        String bill = SiteValidation.trimToNull(req.getBillNumber());
        if (bill != null && bill.length() > 40) throw bad("Bill number max 40 characters");
        String notes = SiteValidation.trimToNull(req.getNotes());
        if (notes != null && notes.length() > 280) throw bad("Notes max 280 characters");
        LocalDate date = null;
        String rawDate = SiteValidation.trimToNull(req.getBillDate());
        if (rawDate != null) {
            try {
                date = LocalDate.parse(rawDate);
            } catch (DateTimeParseException e) {
                throw bad("Bill date must be YYYY-MM-DD");
            }
            if (date.isAfter(LocalDate.now().plusDays(1))) throw bad("Bill date cannot be in the future");
        }
        String source = SiteValidation.trimToNull(req.getSourceType());
        source = source == null ? "TEXT" : source.toUpperCase(Locale.ROOT);
        if (!SOURCES.contains(source)) throw bad("Unknown source type");
        inv.setSupplierId(req.getSupplierId());
        inv.setBillNumber(bill);
        inv.setBillDate(date);
        inv.setSourceType(source);
        inv.setNotes(notes);
        inv.setUpdatedAt(now);
    }

    private SitePurchaseInvoiceDto toDto(SitePurchaseInvoice inv, List<SitePurchaseInvoiceLine> lines, boolean withLines) {
        SiteSupplier supplier = supplierService.findOrNull(inv.getSupplierId());
        int copies = 0;
        int newBooks = 0;
        List<SitePurchaseInvoiceLineDto> dtoLines = new ArrayList<>();
        Map<String, SiteBook> cache = new HashMap<>();
        for (SitePurchaseInvoiceLine l : lines) {
            copies += l.getQuantity() == null ? 0 : l.getQuantity();
            SiteBook match = null;
            if (inv.getStatus() == SitePurchaseInvoiceStatus.DRAFT) {
                String isbn = SiteValidation.toIsbn13(l.getIsbn13());
                if (isbn != null) {
                    match = cache.computeIfAbsent(isbn, k -> bookRepository.findFirstByIsbn13(k).orElse(null));
                }
                if (match == null) newBooks++;
            } else if ("CREATED".equals(l.getCommitResult())) {
                newBooks++;
            }
            if (!withLines) continue;
            dtoLines.add(SitePurchaseInvoiceLineDto.builder()
                    .id(l.getId()).lineNo(l.getLineNo()).isbn13(l.getIsbn13()).hsnCode(l.getHsnCode())
                    .title(l.getTitle()).author(l.getAuthor()).quantity(l.getQuantity()).mrpRupees(l.getMrpRupees())
                    .genre(l.getGenreCode()).coverImageUrl(l.getCoverImageUrl())
                    .matchedBookId(match == null ? null : match.getId())
                    .matchedTitle(match == null ? null : match.getTitle())
                    .matchedStock(match == null ? null : (match.trackedStock() ? match.stockCount() : null))
                    .bookId(l.getBookId()).commitResult(l.getCommitResult())
                    .build());
        }
        return SitePurchaseInvoiceDto.builder()
                .id(inv.getId()).supplierId(inv.getSupplierId())
                .supplierName(supplier == null ? null : supplier.getSupplierName())
                .billNumber(inv.getBillNumber()).billDate(inv.getBillDate()).sourceType(inv.getSourceType())
                .status(inv.getStatus()).notes(inv.getNotes())
                .lineCount(lines.size()).totalCopies(copies).newBooks(newBooks)
                .createdAt(inv.getCreatedAt()).committedAt(inv.getCommittedAt())
                .lines(withLines ? dtoLines : null)
                .build();
    }

    private SitePurchaseInvoice find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Bill not found: " + id));
    }

    private SitePurchaseInvoice requireDraft(Long id) {
        SitePurchaseInvoice inv = find(id);
        if (inv.getStatus() != SitePurchaseInvoiceStatus.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This bill is already " + inv.getStatus().name().toLowerCase(Locale.ROOT));
        }
        return inv;
    }

    private static SiteBookGenre parseGenre(String raw) {
        String g = SiteValidation.trimToNull(raw);
        if (g == null) return SiteBookGenre.BESTSELLERS;
        String key = g.toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_').replace("&", "");
        for (SiteBookGenre e : SiteBookGenre.values()) {
            if (e.name().equals(key)) return e;
        }
        return SiteBookGenre.BESTSELLERS;
    }

    private static String first(Map<String, String> row, String... keys) {
        for (String k : keys) {
            String v = SiteValidation.trimToNull(row.get(k));
            if (v != null) return v;
        }
        return null;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }
}
