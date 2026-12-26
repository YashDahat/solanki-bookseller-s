package com.webappfoundation.site.purchasing;

import com.webappfoundation.dto.BulkUploadResult;
import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.service.SpreadsheetParser;
import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookFormat;
import com.webappfoundation.site.books.SiteBookGenre;
import com.webappfoundation.site.books.SiteBookRepository;
import com.webappfoundation.site.books.SiteBookService;
import com.webappfoundation.site.books.SiteBookUpsertRequest;
import com.webappfoundation.site.books.SiteShelfStatus;
import com.webappfoundation.site.common.SiteValidation;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Batch bill intake: a distributor bill is captured as a DRAFT (read from a photo/PDF by Gemini, or from
 * pasted/scanned text, a spreadsheet or barcode scans), verified line by line, then COMMITTED in one tap.
 * Zero-Stock Master: committing a bill seeds the master catalogue only — it never adds copies. New ISBNs become
 * stock-tracked books at 0 copies marked "Seeded / Pending audit" (cover art and metadata from Google Books /
 * Open Library); ISBNs already in the catalogue keep their live count. Live stock starts only when staff verify
 * the shelf ({@link SiteBookService#verifyShelf}) or scan copies in by hand, so old bills never create phantom stock. On commit every line appends or updates the
 * ISBN's publisher/distributor directory ({@link SiteBookSourceService}). All writes audited (no PII, no keys).
 */
@Service
public class SitePurchaseInvoiceService {

    private static final int MAX_LINES = 300;
    private static final int MAX_QTY = 500;
    private static final int MAX_LOOKUPS = 60;
    private static final long MAX_AI_BYTES = 10L * 1024 * 1024;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MAX_NET = BigDecimal.valueOf(100_000_000L);
    private static final BigDecimal MAX_RATE = BigDecimal.valueOf(200_000L);
    private static final Set<String> SOURCES = Set.of("PHOTO", "PDF", "SPREADSHEET", "TEXT", "SCAN");
    private static final Set<String> AI_MIME = Set.of("image/jpeg", "image/png", "image/webp", "image/heic",
            "image/heif", "application/pdf");
    private static final List<DateTimeFormatter> BILL_DATES = List.of(
            DateTimeFormatter.ofPattern("d/M/yyyy"), DateTimeFormatter.ofPattern("d-M-yyyy"),
            DateTimeFormatter.ofPattern("d.M.yyyy"), DateTimeFormatter.ofPattern("d/M/yy"),
            DateTimeFormatter.ofPattern("d-M-yy"), DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d-MMM-yy", Locale.ENGLISH));

    private final SitePurchaseInvoiceRepository repository;
    private final SitePurchaseInvoiceLineRepository lineRepository;
    private final SiteBookRepository bookRepository;
    private final SiteBookService bookService;
    private final SiteSupplierService supplierService;
    private final SiteSupplierRepository supplierRepository;
    private final SiteBookSourceService bookSourceService;
    private final AuditService auditService;
    private final SpreadsheetParser spreadsheetParser;
    private final SiteGeminiInvoiceExtractor extractor;
    private final SiteBookMetadataLookup metadataLookup;
    private final TransactionTemplate transactionTemplate;
    private final SiteInvoiceRegistryService registryService;

    public SitePurchaseInvoiceService(SitePurchaseInvoiceRepository repository,
                                      SitePurchaseInvoiceLineRepository lineRepository,
                                      SiteBookRepository bookRepository, SiteBookService bookService,
                                      SiteSupplierService supplierService,
                                      SiteSupplierRepository supplierRepository,
                                      SiteBookSourceService bookSourceService,
                                      AuditService auditService, SpreadsheetParser spreadsheetParser,
                                      SiteGeminiInvoiceExtractor extractor, SiteBookMetadataLookup metadataLookup,
                                      TransactionTemplate transactionTemplate,
                                      SiteInvoiceRegistryService registryService) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.bookRepository = bookRepository;
        this.bookService = bookService;
        this.supplierService = supplierService;
        this.supplierRepository = supplierRepository;
        this.bookSourceService = bookSourceService;
        this.auditService = auditService;
        this.spreadsheetParser = spreadsheetParser;
        this.extractor = extractor;
        this.metadataLookup = metadataLookup;
        this.transactionTemplate = transactionTemplate;
        this.registryService = registryService;
    }

    public List<SitePurchaseInvoiceDto> list() {
        List<SitePurchaseInvoice> all = repository.findAllByOrderByCreatedAtDesc();
        Map<Long, List<SitePurchaseInvoiceLine>> lines = all.isEmpty() ? Map.of()
                : lineRepository.findByInvoiceIdIn(all.stream().map(SitePurchaseInvoice::getId).toList()).stream()
                .collect(Collectors.groupingBy(SitePurchaseInvoiceLine::getInvoiceId));
        Map<Long, SiteInvoiceRegistryEntry> registry =
                registryService.byPurchaseInvoice(all.stream().map(SitePurchaseInvoice::getId).toList());
        return all.stream().map(i -> {
            SitePurchaseInvoiceDto dto = toDto(i, lines.getOrDefault(i.getId(), List.of()), false);
            SiteInvoiceRegistryEntry row = registry.get(i.getId());
            dto.setRegistryStatus(row == null ? null : row.getStatus());
            if (row != null && row.getStatus() == SiteInvoiceRegistryStatus.FLAGGED) {
                registryService.duplicateOf(i).ifPresent(dto::setDuplicateOf);
            }
            return dto;
        }).toList();
    }

    public SitePurchaseInvoiceDto get(Long id) {
        SitePurchaseInvoice inv = find(id);
        return withRegistry(toDto(inv, lineRepository.findByInvoiceIdOrderByLineNoAsc(id), true), inv);
    }

    public long draftCount() {
        return repository.countByStatus(SitePurchaseInvoiceStatus.DRAFT);
    }

    public SiteInvoiceAiStatusDto aiStatus() {
        return new SiteInvoiceAiStatusDto(extractor.configured(), extractor.model());
    }

    @Transactional
    public SitePurchaseInvoiceDto create(Integer userId, SitePurchaseInvoiceRequest req) {
        return createDraft(userId, req, null, false);
    }

    /**
     * Gemini intake: photo/PDF -> Gemini -> JSON -> a DRAFT bill on the verification desk. New ISBNs are enriched
     * with title/author/publisher/cover from Google Books / Open Library. Nothing touches stock until commit.
     * Deliberately not one long transaction: the model call and lookups run first, then the draft is saved atomically.
     */
    public SitePurchaseInvoiceDto extract(Integer userId, MultipartFile file, Long supplierId) {
        if (file == null || file.isEmpty()) throw bad("Choose a photo or PDF of the bill");
        if (file.getSize() > MAX_AI_BYTES) throw bad("The bill file is over 10 MB. Take a smaller photo or export the PDF again.");
        String mime = mimeOf(file);
        if (!AI_MIME.contains(mime)) throw bad("The bill must be a JPG, PNG, WebP or HEIC photo, or a PDF");
        if (supplierId != null) supplierService.find(supplierId);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw bad("Could not read the uploaded file");
        }

        SiteExtractedInvoice ex = extractor.extract(bytes, mime);
        List<SiteExtractedInvoiceLine> rows = ex.getLines() == null ? List.of() : ex.getLines();
        List<SitePurchaseInvoiceLineInput> inputs = new ArrayList<>();
        List<Integer> qtyFixed = new ArrayList<>();
        int skipped = 0;
        for (SiteExtractedInvoiceLine l : rows) {
            if (l == null) continue;
            String raw = l.getIsbn13() == null ? null : l.getIsbn13().replaceAll("[^0-9Xx]", "").toUpperCase(Locale.ROOT);
            if (raw != null && raw.isEmpty()) raw = null;
            String isbn = raw == null ? null : SiteValidation.toIsbn13(raw);
            String title = truncate(SiteValidation.trimToNull(l.getTitle()), 200);
            if (isbn == null && raw == null && title == null) {
                skipped++;
                continue;
            }
            if (inputs.size() >= MAX_LINES) {
                skipped++;
                continue;
            }
            Integer qty = l.getQuantity();
            if (qty == null || qty < 1 || qty > MAX_QTY) {
                qtyFixed.add(inputs.size() + 1);
                qty = qty == null || qty < 1 ? 1 : MAX_QTY;
            }
            SitePurchaseInvoiceLineInput in = new SitePurchaseInvoiceLineInput();
            in.setIsbn(isbn != null ? isbn : (raw == null ? null : truncate(raw, 13)));
            in.setTitle(title);
            in.setAuthor(truncate(SiteValidation.trimToNull(l.getAuthor()), 120));
            in.setPublisher(truncate(SiteValidation.trimToNull(l.getPublisher()), 120));
            in.setHsnCode(truncate(SiteValidation.trimToNull(l.getHsnCode()), 12));
            in.setQuantity(qty);
            in.setMrpRupees(rupees(l.getUnitMrp()));
            in.setDiscountPercent(percent(l.getDiscountPercent()));
            in.setNetValue(money(l.getNetValue()));
            in.setUnitNetRate(rate(l.getUnitNetRate()));
            inputs.add(in);
        }
        if (inputs.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "No book lines could be read from this bill. Try a sharper, straight-on photo, or type the lines in.");
        }
        int enriched = enrich(inputs);

        String distributor = truncate(SiteValidation.trimToNull(ex.getDistributorName()), 120);
        String publisher = truncate(SiteValidation.trimToNull(ex.getPublisherName()), 120);
        SitePurchaseInvoiceRequest req = new SitePurchaseInvoiceRequest();
        req.setSupplierId(supplierId != null ? supplierId : matchSupplier(ex.getDistributorName()));
        req.setBillNumber(truncate(SiteValidation.trimToNull(ex.getInvoiceNo()), 40));
        LocalDate date = billDate(ex.getInvoiceDate());
        req.setBillDate(date == null ? null : date.toString());
        req.setDistributorName(distributor);
        req.setPublisherName(publisher);
        req.setSourceType("application/pdf".equals(mime) ? "PDF" : "PHOTO");
        StringBuilder notes = new StringBuilder("Read by Gemini");
        if (file.getOriginalFilename() != null) notes.append(" from ").append(truncate(file.getOriginalFilename(), 80));
        if (!qtyFixed.isEmpty()) notes.append(". Check quantity on line ").append(joinNums(qtyFixed));
        if (skipped > 0) notes.append(". ").append(skipped).append(" unreadable row").append(skipped == 1 ? "" : "s").append(" skipped");
        req.setNotes(truncate(notes.toString(), 280));
        req.setLines(inputs);

        SitePurchaseInvoiceDto dto = transactionTemplate.execute(s -> createDraft(userId, req, distributor, true));
        auditService.record("SITE_PURCHASE_INVOICE_AI_EXTRACTED", "SUCCESS", "SITE_PURCHASE_INVOICE",
                dto == null ? null : String.valueOf(dto.getId()),
                "model=" + extractor.model() + " lines=" + inputs.size() + " skipped=" + skipped + " enriched=" + enriched
                        + " qtyFixed=" + qtyFixed.size() + " headerPublisher=" + (publisher != null));
        return dto;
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
        registryService.stage(saved, savedLines);
        auditService.record("SITE_PURCHASE_INVOICE_UPDATED", "SUCCESS", "SITE_PURCHASE_INVOICE", String.valueOf(id),
                "lines=" + savedLines.size());
        return withRegistry(toDto(saved, savedLines, true), saved);
    }

    @Transactional
    public SitePurchaseInvoiceDto discard(Long id) {
        SitePurchaseInvoice inv = requireDraft(id);
        inv.setStatus(SitePurchaseInvoiceStatus.DISCARDED);
        inv.setUpdatedAt(Instant.now());
        SitePurchaseInvoice saved = repository.save(inv);
        registryService.onDiscard(saved);
        auditService.record("SITE_PURCHASE_INVOICE_DISCARDED", "SUCCESS", "SITE_PURCHASE_INVOICE", String.valueOf(id), null);
        return withRegistry(toDto(saved, lineRepository.findByInvoiceIdOrderByLineNoAsc(id), true), saved);
    }

    /**
     * One-tap catalogue commit (Zero-Stock Master): all lines or nothing. New books missing details are enriched
     * first, then created at 0 copies pending a shelf audit; existing books are matched without touching stock.
     * Every line appends/updates the ISBN's publisher + distributor source (rate, discount, bill date) — never
     * overwriting another publisher.
     */
    @Transactional
    public SitePurchaseInvoiceDto commit(Long id) {
        SitePurchaseInvoice inv = requireDraft(id);
        // Duplicate ingestion blocker: a bill already added to stock (same supplier + invoice number) never commits.
        registryService.assertNotDuplicate(inv);
        List<SitePurchaseInvoiceLine> lines = lineRepository.findByInvoiceIdOrderByLineNoAsc(id);
        if (lines.isEmpty()) throw bad("This bill has no lines to add");
        int lookups = 0;
        for (SitePurchaseInvoiceLine l : lines) {
            String isbn = SiteValidation.toIsbn13(l.getIsbn13());
            if (isbn == null || lookups >= MAX_LOOKUPS) continue;
            boolean incomplete = SiteValidation.trimToNull(l.getTitle()) == null
                    || SiteValidation.trimToNull(l.getAuthor()) == null
                    || SiteValidation.trimToNull(l.getCoverImageUrl()) == null;
            if (!incomplete || bookRepository.findFirstByIsbn13(isbn).isPresent()) continue;
            lookups++;
            metadataLookup.find(isbn).ifPresent(m -> {
                if (SiteValidation.trimToNull(l.getTitle()) == null) l.setTitle(m.title());
                if (SiteValidation.trimToNull(l.getAuthor()) == null) l.setAuthor(m.author());
                if (SiteValidation.trimToNull(l.getPublisher()) == null) l.setPublisher(m.publisher());
                if (SiteValidation.trimToNull(l.getCoverImageUrl()) == null) l.setCoverImageUrl(m.coverUrl());
            });
        }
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

        int matched = 0;
        int created = 0;
        int copies = 0;
        int sources = 0;
        for (SitePurchaseInvoiceLine l : lines) {
            String isbn = SiteValidation.toIsbn13(l.getIsbn13());
            SiteBook existing = bookRepository.findFirstByIsbn13(isbn).orElse(null);
            Long bookId;
            if (existing != null) {
                // Shelf count untouched: copies on a bill are not proof they are on the rack today.
                bookId = existing.getId();
                l.setCommitResult("MATCHED");
                matched++;
            } else {
                SiteBookUpsertRequest nb = new SiteBookUpsertRequest();
                nb.setTitle(l.getTitle().trim());
                nb.setAuthor(l.getAuthor().trim());
                nb.setIsbn13(isbn);
                nb.setGenre(parseGenre(l.getGenreCode()));
                nb.setFormat(SiteBookFormat.PAPERBACK);
                nb.setPriceRupees(l.getMrpRupees());
                nb.setMrpRupees(l.getMrpRupees());
                nb.setShelfStatus(SiteShelfStatus.CAN_SOURCE);
                nb.setCoverImageUrl(SiteValidation.trimToNull(l.getCoverImageUrl()));
                nb.setActive(true);
                nb.setFeatured(false);
                nb.setDemo(false);
                nb.setStockTracked(true);
                nb.setStockOnHand(0);
                nb.setPendingAudit(true);
                nb.setLowStockThreshold(SiteBook.DEFAULT_LOW_STOCK_THRESHOLD);
                bookId = bookService.create(nb).getId();
                l.setCommitResult("CREATED");
                created++;
            }
            l.setBookId(bookId);
            copies += l.getQuantity();
            if (bookSourceService.recordFromInvoice(bookId, isbn, inv, l) != null) sources++;
        }
        lineRepository.saveAll(lines);
        Instant now = Instant.now();
        inv.setStatus(SitePurchaseInvoiceStatus.COMMITTED);
        inv.setCommittedAt(now);
        inv.setUpdatedAt(now);
        SitePurchaseInvoice saved = repository.save(inv);
        registryService.markProcessed(saved, lines);
        auditService.record("SITE_PURCHASE_INVOICE_COMMITTED", "SUCCESS", "SITE_PURCHASE_INVOICE", String.valueOf(id),
                "lines=" + lines.size() + " billedCopies=" + copies + " stockAdded=0 matched=" + matched
                        + " seededPendingAudit=" + created
                        + " enrichedAtCommit=" + lookups + " sourcesRecorded=" + sources);
        return withRegistry(toDto(saved, lines, true), saved);
    }

    /**
     * Columns: isbn (or isbn13), title, author, publisher, quantity (or qty), mrp, discount, net, rate, hsn, genre.
     * Every valid row goes into ONE new DRAFT bill for verification on the desk (nothing touches stock until it is
     * committed).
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
            in.setPublisher(row.get("publisher"));
            in.setHsnCode(first(row, "hsn", "hsncode"));
            in.setGenre(row.get("genre"));
            String qtyRaw = first(row, "quantity", "qty");
            in.setQuantity(qtyRaw == null ? null : SiteValidation.parseInt(qtyRaw));
            String mrpRaw = first(row, "mrp", "mrprupees");
            in.setMrpRupees(mrpRaw == null ? null : rupees(decimal(mrpRaw)));
            String discRaw = first(row, "discount", "disc", "discountpercent");
            in.setDiscountPercent(discRaw == null ? null : decimal(discRaw));
            String netRaw = first(row, "net", "netvalue", "netamount");
            in.setNetValue(netRaw == null ? null : decimal(netRaw));
            String rateRaw = first(row, "rate", "netrate", "unitnetrate");
            in.setUnitNetRate(rateRaw == null ? null : decimal(rateRaw));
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

    private SitePurchaseInvoiceDto createDraft(Integer userId, SitePurchaseInvoiceRequest req, String distributorName,
                                               boolean aiExtracted) {
        List<SitePurchaseInvoiceLine> lines = draftLines(req);
        Instant now = Instant.now();
        SitePurchaseInvoice inv = SitePurchaseInvoice.builder()
                .status(SitePurchaseInvoiceStatus.DRAFT).createdAt(now).createdByUserId(userId)
                .distributorName(distributorName).aiExtracted(aiExtracted).build();
        applyHeader(inv, req, now);
        SitePurchaseInvoice saved = repository.save(inv);
        for (SitePurchaseInvoiceLine l : lines) l.setInvoiceId(saved.getId());
        List<SitePurchaseInvoiceLine> savedLines = lineRepository.saveAll(lines);
        registryService.stage(saved, savedLines);
        auditService.record("SITE_PURCHASE_INVOICE_DRAFTED", "SUCCESS", "SITE_PURCHASE_INVOICE",
                String.valueOf(saved.getId()), "source=" + saved.getSourceType() + " lines=" + savedLines.size()
                        + (aiExtracted ? " ai=true" : ""));
        return withRegistry(toDto(saved, savedLines, true), saved);
    }

    /** Fills title/author/publisher/cover for lines whose ISBN is not in the catalogue yet. Returns lines filled. */
    private int enrich(List<SitePurchaseInvoiceLineInput> inputs) {
        int lookups = 0;
        int filled = 0;
        for (SitePurchaseInvoiceLineInput in : inputs) {
            if (lookups >= MAX_LOOKUPS) break;
            String isbn = SiteValidation.toIsbn13(in.getIsbn());
            if (isbn == null) continue;
            boolean incomplete = in.getTitle() == null || in.getAuthor() == null || in.getCoverImageUrl() == null
                    || in.getPublisher() == null;
            if (!incomplete || bookRepository.findFirstByIsbn13(isbn).isPresent()) continue;
            lookups++;
            Optional<SiteBookMeta> meta = metadataLookup.find(isbn);
            if (meta.isEmpty()) continue;
            SiteBookMeta m = meta.get();
            if (in.getTitle() == null) in.setTitle(m.title());
            if (in.getAuthor() == null) in.setAuthor(m.author());
            if (in.getPublisher() == null) in.setPublisher(m.publisher());
            if (in.getCoverImageUrl() == null) in.setCoverImageUrl(m.coverUrl());
            filled++;
        }
        return filled;
    }

    /** Picks the supplier the bill came from: exact name, or the IBD supplier for an India Book Distributors bill. */
    private Long matchSupplier(String distributorName) {
        String d = SiteValidation.trimToNull(distributorName);
        if (d == null) return null;
        Optional<SiteSupplier> exact = supplierRepository.findFirstBySupplierNameIgnoreCase(d);
        if (exact.isPresent()) return exact.get().getId();
        String lower = d.toLowerCase(Locale.ROOT);
        boolean ibd = lower.contains("india book") || lower.matches(".*\\bibd\\b.*");
        if (!ibd) return null;
        return supplierRepository.findAllByOrderBySupplierNameAsc().stream()
                .filter(s -> s.getSupplierName() != null)
                .filter(s -> {
                    String n = s.getSupplierName().toLowerCase(Locale.ROOT);
                    return n.contains("india book") || n.matches(".*\\bibd\\b.*");
                })
                .map(SiteSupplier::getId)
                .findFirst().orElse(null);
    }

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
                    .publisher(truncate(SiteValidation.trimToNull(l.getPublisher()), 120))
                    .quantity(l.getQuantity())
                    .mrpRupees(l.getMrpRupees())
                    .discountPercent(l.getDiscountPercent() == null ? null : l.getDiscountPercent().setScale(2, RoundingMode.HALF_UP))
                    .netValue(l.getNetValue() == null ? null : l.getNetValue().setScale(2, RoundingMode.HALF_UP))
                    .unitNetRate(l.getUnitNetRate() == null ? null : l.getUnitNetRate().setScale(2, RoundingMode.HALF_UP))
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
        if (l.getDiscountPercent() != null
                && (l.getDiscountPercent().signum() < 0 || l.getDiscountPercent().compareTo(HUNDRED) > 0)) {
            return "discount must be between 0 and 100 percent";
        }
        if (l.getNetValue() != null && (l.getNetValue().signum() < 0 || l.getNetValue().compareTo(MAX_NET) > 0)) {
            return "net value must be between ₹0 and ₹10,00,00,000";
        }
        if (l.getUnitNetRate() != null && (l.getUnitNetRate().signum() < 0 || l.getUnitNetRate().compareTo(MAX_RATE) > 0)) {
            return "net rate per copy must be between ₹0 and ₹2,00,000";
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
        if (req.getDistributorName() != null) {
            String d = SiteValidation.trimToNull(req.getDistributorName());
            if (d != null && d.length() > 120) throw bad("Distributor name max 120 characters");
            inv.setDistributorName(d);
        }
        if (req.getPublisherName() != null) {
            String p = SiteValidation.trimToNull(req.getPublisherName());
            if (p != null && p.length() > 120) throw bad("Publisher name max 120 characters");
            inv.setPublisherName(p);
        }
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
        BigDecimal net = null;
        List<SitePurchaseInvoiceLineDto> dtoLines = new ArrayList<>();
        Map<String, SiteBook> cache = new HashMap<>();
        List<SiteBook> matches = new ArrayList<>();
        for (SitePurchaseInvoiceLine l : lines) {
            SiteBook match = null;
            if (inv.getStatus() == SitePurchaseInvoiceStatus.DRAFT) {
                String isbn = SiteValidation.toIsbn13(l.getIsbn13());
                if (isbn != null) match = cache.computeIfAbsent(isbn, k -> bookRepository.findFirstByIsbn13(k).orElse(null));
            }
            matches.add(match);
        }
        Map<Long, List<SiteBookSource>> sourcesByBook = !withLines ? Map.of()
                : bookSourceService.byBook(matches.stream().filter(b -> b != null).map(SiteBook::getId).distinct().toList());
        int i = 0;
        for (SitePurchaseInvoiceLine l : lines) {
            SiteBook match = matches.get(i++);
            copies += l.getQuantity() == null ? 0 : l.getQuantity();
            if (l.getNetValue() != null) net = net == null ? l.getNetValue() : net.add(l.getNetValue());
            if (inv.getStatus() == SitePurchaseInvoiceStatus.DRAFT) {
                if (match == null) newBooks++;
            } else if ("CREATED".equals(l.getCommitResult())) {
                newBooks++;
            }
            if (!withLines) continue;
            dtoLines.add(SitePurchaseInvoiceLineDto.builder()
                    .id(l.getId()).lineNo(l.getLineNo()).isbn13(l.getIsbn13()).hsnCode(l.getHsnCode())
                    .title(l.getTitle()).author(l.getAuthor()).publisher(l.getPublisher())
                    .quantity(l.getQuantity()).mrpRupees(l.getMrpRupees())
                    .discountPercent(l.getDiscountPercent()).netValue(l.getNetValue()).unitNetRate(l.getUnitNetRate())
                    .genre(l.getGenreCode()).coverImageUrl(l.getCoverImageUrl())
                    .matchedBookId(match == null ? null : match.getId())
                    .matchedTitle(match == null ? null : match.getTitle())
                    .matchedStock(match == null ? null : (match.trackedStock() ? match.stockCount() : null))
                    .matchedSourceCount(match == null ? null : sourcesByBook.getOrDefault(match.getId(), List.of()).size())
                    .bookId(l.getBookId()).commitResult(l.getCommitResult())
                    .build());
        }
        return SitePurchaseInvoiceDto.builder()
                .id(inv.getId()).supplierId(inv.getSupplierId())
                .supplierName(supplier == null ? null : supplier.getSupplierName())
                .billNumber(inv.getBillNumber()).billDate(inv.getBillDate())
                .distributorName(inv.getDistributorName())
                .publisherName(inv.getPublisherName())
                .sourceType(inv.getSourceType())
                .aiExtracted(Boolean.TRUE.equals(inv.getAiExtracted()))
                .status(inv.getStatus()).notes(inv.getNotes())
                .lineCount(lines.size()).totalCopies(copies).newBooks(newBooks)
                .netValueTotal(net)
                .createdAt(inv.getCreatedAt()).committedAt(inv.getCommittedAt())
                .lines(withLines ? dtoLines : null)
                .build();
    }

    /** Adds the registry status and, for a draft that matches a bill already in stock, the original bill. */
    private SitePurchaseInvoiceDto withRegistry(SitePurchaseInvoiceDto dto, SitePurchaseInvoice inv) {
        Map<Long, SiteInvoiceRegistryEntry> row = registryService.byPurchaseInvoice(List.of(inv.getId()));
        SiteInvoiceRegistryEntry e = row.get(inv.getId());
        dto.setRegistryStatus(e == null ? null : e.getStatus());
        registryService.duplicateOf(inv).ifPresent(d -> {
            dto.setDuplicateOf(d);
            dto.setDuplicateMessage(SiteInvoiceRegistryService.message(d));
        });
        return dto;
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

    private static String mimeOf(MultipartFile file) {
        String ct = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT).trim();
        if (ct.equals("image/jpg")) ct = "image/jpeg";
        if (AI_MIME.contains(ct)) return ct;
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) return "application/pdf";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".webp")) return "image/webp";
        if (name.endsWith(".heic")) return "image/heic";
        if (name.endsWith(".heif")) return "image/heif";
        return ct;
    }

    private static LocalDate billDate(String raw) {
        String d = SiteValidation.trimToNull(raw);
        if (d == null) return null;
        LocalDate parsed = null;
        try {
            parsed = LocalDate.parse(d);
        } catch (DateTimeParseException e) {
            for (DateTimeFormatter f : BILL_DATES) {
                try {
                    parsed = LocalDate.parse(d, f);
                    break;
                } catch (DateTimeParseException ignored) {
                    // try the next layout
                }
            }
        }
        if (parsed == null || parsed.isAfter(LocalDate.now().plusDays(1)) || parsed.getYear() < 2000) return null;
        return parsed;
    }

    private static Integer rupees(BigDecimal v) {
        if (v == null) return null;
        BigDecimal r = v.setScale(0, RoundingMode.HALF_UP);
        if (r.signum() < 0 || r.compareTo(BigDecimal.valueOf(200000)) > 0) return null;
        return r.intValue();
    }

    private static BigDecimal percent(BigDecimal v) {
        if (v == null || v.signum() < 0 || v.compareTo(HUNDRED) > 0) return null;
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(BigDecimal v) {
        if (v == null || v.signum() < 0 || v.compareTo(MAX_NET) > 0) return null;
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal rate(BigDecimal v) {
        if (v == null || v.signum() < 0 || v.compareTo(MAX_RATE) > 0) return null;
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal decimal(String raw) {
        String s = raw == null ? "" : raw.replaceAll("[^0-9.\\-]", "");
        if (s.isEmpty()) return null;
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String joinNums(List<Integer> nums) {
        return nums.stream().limit(10).map(String::valueOf).collect(Collectors.joining(", "));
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

