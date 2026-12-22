package com.webappfoundation.site.purchasing;

import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookRepository;
import com.webappfoundation.site.common.SiteShopHours;
import com.webappfoundation.site.common.SiteShopSettingService;
import com.webappfoundation.site.counter.SiteCounterSale;
import com.webappfoundation.site.counter.SiteCounterSaleLine;
import com.webappfoundation.site.counter.SiteCounterSaleLineRepository;
import com.webappfoundation.site.counter.SiteCounterSaleRepository;
import com.webappfoundation.site.counter.SiteCounterSaleStatus;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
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
 * Restock engine. Demand = copies sold at the counter over the last 7 days; the suggestion covers the next
 * 7 days with weekend days weighted 1.5x, plus the book's low-stock buffer, minus what is on hand. Suggestions
 * are grouped per supplier into DRAFT purchase orders (nightly at closing, or on demand), which Anand reviews,
 * approves and sends. Each ISBN is routed to the supplier of its preferred publisher/distributor source (falling
 * back to the book's restock link); a draft line can be switched to another of the ISBN's sources before approval.
 * Writes and exports are audited.
 */
@Service
public class SiteRestockService {

    public static final LocalTime NIGHTLY_RUN = LocalTime.of(21, 0);
    static final int LOOKBACK_DAYS = 7;
    static final int COVER_WEEKDAYS = 5;
    static final int COVER_WEEKEND_DAYS = 2;
    static final double WEEKEND_FACTOR = 1.5;
    private static final int MAX_ORDER_QTY = 500;
    private static final String SHOP_NAME = "Solanki Booksellers";

    private final SiteRestockOrderRepository repository;
    private final SiteRestockOrderLineRepository lineRepository;
    private final SiteBookRepository bookRepository;
    private final SiteCounterSaleRepository saleRepository;
    private final SiteCounterSaleLineRepository saleLineRepository;
    private final SiteSupplierService supplierService;
    private final SiteBookSourceService bookSourceService;
    private final SiteShopSettingService shopSettingService;
    private final AuditService auditService;

    public SiteRestockService(SiteRestockOrderRepository repository, SiteRestockOrderLineRepository lineRepository,
                              SiteBookRepository bookRepository, SiteCounterSaleRepository saleRepository,
                              SiteCounterSaleLineRepository saleLineRepository, SiteSupplierService supplierService,
                              SiteBookSourceService bookSourceService,
                              SiteShopSettingService shopSettingService, AuditService auditService) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.bookRepository = bookRepository;
        this.saleRepository = saleRepository;
        this.saleLineRepository = saleLineRepository;
        this.supplierService = supplierService;
        this.bookSourceService = bookSourceService;
        this.shopSettingService = shopSettingService;
        this.auditService = auditService;
    }

    /** Open orders (DRAFT / APPROVED) plus the 20 most recent SENT / CANCELLED ones. */
    public List<SiteRestockOrderDto> list() {
        List<SiteRestockOrder> orders = new ArrayList<>(repository.findByStatusInOrderByGeneratedAtDesc(
                List.of(SiteRestockOrderStatus.DRAFT, SiteRestockOrderStatus.APPROVED)));
        orders.addAll(repository.findTop20ByStatusInOrderByGeneratedAtDesc(
                List.of(SiteRestockOrderStatus.SENT, SiteRestockOrderStatus.CANCELLED)));
        if (orders.isEmpty()) return List.of();
        Map<Long, List<SiteRestockOrderLine>> lines = lineRepository
                .findByRestockOrderIdIn(orders.stream().map(SiteRestockOrder::getId).toList()).stream()
                .collect(Collectors.groupingBy(SiteRestockOrderLine::getRestockOrderId));
        Map<Long, List<SiteBookSource>> sources = bookSourceService.byBook(lines.values().stream()
                .flatMap(List::stream).map(SiteRestockOrderLine::getBookId).distinct().toList());
        Map<Long, String> names = bookSourceService.supplierNames();
        return orders.stream().map(o -> toDto(o, lines.getOrDefault(o.getId(), List.of()), sources, names)).toList();
    }

    public long count(SiteRestockOrderStatus status) {
        return repository.countByStatus(status);
    }

    /** bookId → supplier to restock from: the preferred source's supplier, else the book's restock link. */
    Map<Long, Long> routing() {
        Map<Long, Long> out = new HashMap<>(supplierService.assignmentMap());
        out.putAll(bookSourceService.preferredSupplierMap());
        return out;
    }

    /** Rebuild today's DRAFT orders from current stock + 7-day counter-sale velocity. Approved orders are kept. */
    @Transactional
    public List<SiteRestockOrderDto> generate(String trigger) {
        String by = "NIGHTLY".equals(trigger) ? "NIGHTLY" : "MANUAL";
        List<SiteRestockOrder> oldDrafts = repository.findByStatus(SiteRestockOrderStatus.DRAFT);
        if (!oldDrafts.isEmpty()) {
            lineRepository.deleteAll(lineRepository.findByRestockOrderIdIn(oldDrafts.stream().map(SiteRestockOrder::getId).toList()));
            repository.deleteAll(oldDrafts);
        }
        Set<Long> alreadyOrdered = booksOnOpenOrders();
        Map<Long, Integer> sold = soldLastWeek();
        Map<Long, Long> supplierOf = routing();

        Map<Long, List<SiteRestockOrderLine>> bySupplier = new LinkedHashMap<>();
        for (SiteBook b : bookRepository.findByActiveTrue()) {
            // Titles seeded from old bills and not yet counted on the shelf are not real shortages: skip them.
            if (!b.trackedStock() || b.awaitingAudit() || alreadyOrdered.contains(b.getId())) continue;
            int onHand = Math.max(b.stockCount(), 0);
            int soldQty = sold.getOrDefault(b.getId(), 0);
            int qty = suggest(onHand, soldQty, b.threshold());
            if (qty <= 0) continue;
            Long supplierId = supplierOf.get(b.getId());
            if (supplierId != null && supplierService.findOrNull(supplierId) == null) supplierId = null;
            bySupplier.computeIfAbsent(supplierId == null ? 0L : supplierId, k -> new ArrayList<>())
                    .add(SiteRestockOrderLine.builder()
                            .bookId(b.getId()).titleSnapshot(b.getTitle()).authorSnapshot(b.getAuthor())
                            .isbn13(b.getIsbn13()).onHand(onHand).soldLast7(soldQty)
                            .suggestedQty(qty).orderQty(qty)
                            .build());
        }

        Instant now = Instant.now();
        LocalDate today = SiteShopHours.today();
        List<SiteRestockOrderDto> out = new ArrayList<>();
        int titles = 0;
        int copies = 0;
        for (Map.Entry<Long, List<SiteRestockOrderLine>> e : bySupplier.entrySet()) {
            SiteRestockOrder order = repository.save(SiteRestockOrder.builder()
                    .supplierId(e.getKey() == 0L ? null : e.getKey())
                    .status(SiteRestockOrderStatus.DRAFT).batchDate(today)
                    .generatedBy(by).generatedAt(now)
                    .build());
            for (SiteRestockOrderLine l : e.getValue()) l.setRestockOrderId(order.getId());
            List<SiteRestockOrderLine> saved = lineRepository.saveAll(e.getValue());
            titles += saved.size();
            copies += saved.stream().mapToInt(SiteRestockOrderLine::getOrderQty).sum();
            out.add(toDto(order, saved));
        }
        auditService.record("SITE_RESTOCK_GENERATED", "SUCCESS", "SITE_RESTOCK_ORDER", null,
                "by=" + by + " orders=" + out.size() + " titles=" + titles + " copies=" + copies);
        return out;
    }

    /** Suggested copies to order: cover next week's demand (weekend weighted) + the low-stock buffer. */
    static int suggest(int onHand, int soldLast7, int threshold) {
        double daily = soldLast7 / (double) LOOKBACK_DAYS;
        double expected = daily * (COVER_WEEKDAYS + COVER_WEEKEND_DAYS * WEEKEND_FACTOR);
        int target = (int) Math.ceil(expected) + Math.max(threshold, 0);
        int qty = target - onHand;
        if (qty <= 0 && onHand <= threshold) qty = 1;   // at/below the warning level: always top up a little
        return Math.min(Math.max(qty, 0), MAX_ORDER_QTY);
    }

    @Transactional
    public SiteRestockOrderDto updateLines(Long id, SiteRestockLinesRequest req) {
        SiteRestockOrder order = requireStatus(id, SiteRestockOrderStatus.DRAFT, "edited");
        if (req == null || req.getLines() == null || req.getLines().isEmpty()) {
            throw bad("Send at least one line");
        }
        Map<Long, SiteRestockOrderLine> lines = lineRepository.findByRestockOrderIdOrderByTitleSnapshotAsc(id).stream()
                .collect(Collectors.toMap(SiteRestockOrderLine::getId, l -> l));
        List<SiteRestockOrderLine> removed = new ArrayList<>();
        for (SiteRestockLineUpdate u : req.getLines()) {
            SiteRestockOrderLine l = u == null ? null : lines.get(u.getLineId());
            if (l == null) throw bad("Line not on this order");
            if (u.getOrderQty() == null || u.getOrderQty() < 0 || u.getOrderQty() > MAX_ORDER_QTY) {
                throw bad("Quantity must be 0-" + MAX_ORDER_QTY);
            }
            if (u.getOrderQty() == 0) removed.add(l);
            else l.setOrderQty(u.getOrderQty());
        }
        lineRepository.saveAll(lines.values().stream().filter(l -> !removed.contains(l)).toList());
        lineRepository.deleteAll(removed);
        List<SiteRestockOrderLine> left = lineRepository.findByRestockOrderIdOrderByTitleSnapshotAsc(id);
        if (left.isEmpty()) {
            order.setStatus(SiteRestockOrderStatus.CANCELLED);
            repository.save(order);
        }
        auditService.record("SITE_RESTOCK_EDITED", "SUCCESS", "SITE_RESTOCK_ORDER", String.valueOf(id),
                "lines=" + left.size() + " removed=" + removed.size());
        return toDto(order, left);
    }

    /**
     * Quick switch: move one line of a DRAFT order onto the DRAFT order of another supplier (created if needed).
     * An order left empty is removed. With makePreferred, that supplier also becomes the ISBN's preferred source,
     * so tonight's run routes the title there too. Returns all orders (both cards change).
     */
    @Transactional
    public List<SiteRestockOrderDto> moveLine(Long orderId, Long lineId, SiteRestockMoveRequest req) {
        SiteRestockOrder from = requireStatus(orderId, SiteRestockOrderStatus.DRAFT, "changed");
        if (req == null || req.getSupplierId() == null) throw bad("Choose the supplier to order this book from");
        SiteSupplier target = supplierService.find(req.getSupplierId());
        SiteRestockOrderLine line = lineRepository.findById(lineId)
                .filter(l -> l.getRestockOrderId().equals(orderId))
                .orElseThrow(() -> bad("Line not on this order"));
        boolean prefer = Boolean.TRUE.equals(req.getMakePreferred());
        if (!target.getId().equals(from.getSupplierId())) {
            SiteRestockOrder to = repository.findByStatus(SiteRestockOrderStatus.DRAFT).stream()
                    .filter(o -> target.getId().equals(o.getSupplierId()))
                    .findFirst()
                    .orElseGet(() -> repository.save(SiteRestockOrder.builder()
                            .supplierId(target.getId()).status(SiteRestockOrderStatus.DRAFT)
                            .batchDate(from.getBatchDate()).generatedBy(from.getGeneratedBy())
                            .generatedAt(Instant.now())
                            .build()));
            line.setRestockOrderId(to.getId());
            lineRepository.save(line);
            if (lineRepository.findByRestockOrderIdOrderByTitleSnapshotAsc(orderId).isEmpty()) repository.delete(from);
        }
        if (prefer) bookSourceService.ensureForSupplier(line.getBookId(), target.getId(), true);
        auditService.record("SITE_RESTOCK_LINE_MOVED", "SUCCESS", "SITE_RESTOCK_ORDER", String.valueOf(orderId),
                "book=" + line.getBookId() + " toSupplier=" + target.getId() + " preferred=" + prefer);
        return list();
    }

    @Transactional
    public SiteRestockOrderDto approve(Long id) {
        SiteRestockOrder order = requireStatus(id, SiteRestockOrderStatus.DRAFT, "approved");
        List<SiteRestockOrderLine> lines = lineRepository.findByRestockOrderIdOrderByTitleSnapshotAsc(id);
        if (lines.isEmpty()) throw bad("This order has no lines");
        order.setStatus(SiteRestockOrderStatus.APPROVED);
        order.setApprovedAt(Instant.now());
        repository.save(order);
        auditService.record("SITE_RESTOCK_APPROVED", "SUCCESS", "SITE_RESTOCK_ORDER", String.valueOf(id),
                "supplier=" + order.getSupplierId() + " lines=" + lines.size());
        return toDto(order, lines);
    }

    @Transactional
    public SiteRestockOrderDto markSent(Long id) {
        SiteRestockOrder order = requireStatus(id, SiteRestockOrderStatus.APPROVED, "marked sent");
        if (order.getSupplierId() == null) throw bad("Choose a supplier for these books first");
        order.setStatus(SiteRestockOrderStatus.SENT);
        order.setSentAt(Instant.now());
        repository.save(order);
        auditService.record("SITE_RESTOCK_SENT", "SUCCESS", "SITE_RESTOCK_ORDER", String.valueOf(id),
                "supplier=" + order.getSupplierId());
        return toDto(order, lineRepository.findByRestockOrderIdOrderByTitleSnapshotAsc(id));
    }

    @Transactional
    public SiteRestockOrderDto cancel(Long id) {
        SiteRestockOrder order = find(id);
        if (order.getStatus() != SiteRestockOrderStatus.DRAFT && order.getStatus() != SiteRestockOrderStatus.APPROVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only draft or approved orders can be cancelled");
        }
        order.setStatus(SiteRestockOrderStatus.CANCELLED);
        repository.save(order);
        auditService.record("SITE_RESTOCK_CANCELLED", "SUCCESS", "SITE_RESTOCK_ORDER", String.valueOf(id), null);
        return toDto(order, lineRepository.findByRestockOrderIdOrderByTitleSnapshotAsc(id));
    }

    /** The purchase order as a formatted .xlsx (audited as an export), with each title's publisher. */
    public byte[] xlsx(Long id) {
        SiteRestockOrder order = find(id);
        List<SiteRestockOrderLine> lines = lineRepository.findByRestockOrderIdOrderByTitleSnapshotAsc(id);
        SiteSupplier supplier = supplierService.findOrNull(order.getSupplierId());
        Map<Long, List<SiteBookSource>> sources = bookSourceService.byBook(
                lines.stream().map(SiteRestockOrderLine::getBookId).distinct().toList());
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Purchase order");
            Font bold = wb.createFont();
            bold.setBold(true);
            CellStyle head = wb.createCellStyle();
            head.setFont(bold);
            Font big = wb.createFont();
            big.setBold(true);
            big.setFontHeightInPoints((short) 14);
            CellStyle title = wb.createCellStyle();
            title.setFont(big);

            int r = 0;
            cell(sheet.createRow(r++), 0, SHOP_NAME + " — Purchase order", title);
            cell(sheet.createRow(r++), 0, "Supplier: " + supplierLabel(supplier), null);
            cell(sheet.createRow(r++), 0, "PO number: " + poNumber(order), null);
            cell(sheet.createRow(r++), 0, "Date: " + order.getBatchDate(), null);
            r++;
            Row header = sheet.createRow(r++);
            String[] cols = {"#", "ISBN", "Title", "Author", "Publisher", "Quantity"};
            for (int i = 0; i < cols.length; i++) cell(header, i, cols[i], head);
            int n = 0;
            int total = 0;
            for (SiteRestockOrderLine l : lines) {
                Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue(++n);
                cell(row, 1, l.getIsbn13() == null ? "" : l.getIsbn13(), null);
                cell(row, 2, l.getTitleSnapshot(), null);
                cell(row, 3, l.getAuthorSnapshot() == null ? "" : l.getAuthorSnapshot(), null);
                SiteBookSource src = sourceFor(sources.getOrDefault(l.getBookId(), List.of()), order.getSupplierId());
                cell(row, 4, src == null || src.getPublisherName() == null ? "" : src.getPublisherName(), null);
                row.createCell(5).setCellValue(l.getOrderQty());
                total += l.getOrderQty();
            }
            Row tot = sheet.createRow(r);
            cell(tot, 4, "Total copies", head);
            Cell t = tot.createCell(5);
            t.setCellValue(total);
            t.setCellStyle(head);
            sheet.setColumnWidth(0, 5 * 256);
            sheet.setColumnWidth(1, 16 * 256);
            sheet.setColumnWidth(2, 44 * 256);
            sheet.setColumnWidth(3, 26 * 256);
            sheet.setColumnWidth(4, 24 * 256);
            sheet.setColumnWidth(5, 10 * 256);
            wb.write(out);
            auditService.record("SITE_RESTOCK_EXPORTED", "SUCCESS", "SITE_RESTOCK_ORDER", String.valueOf(id),
                    "lines=" + lines.size() + " copies=" + total);
            return out.toByteArray();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not build the Excel sheet");
        }
    }

    public String fileName(Long id) {
        return poNumber(find(id)) + ".xlsx";
    }

    /** Next 9:00 PM closing run in shop time. */
    public ZonedDateTime nextRun() {
        ZonedDateTime now = SiteShopHours.now();
        ZonedDateTime run = now.toLocalDate().atTime(NIGHTLY_RUN).atZone(SiteShopHours.ZONE);
        return run.isAfter(now) ? run : run.plusDays(1);
    }

    /** wa.me link to the shop's own WhatsApp with a short review card of the open drafts (null when none / no number). */
    public String reviewWhatsappUrl() {
        String number = SiteSupplierService.normaliseWhatsapp(shopSettingService.get().getWhatsappNumber());
        if (number == null) return null;
        List<SiteRestockOrderDto> drafts = list().stream()
                .filter(o -> o.getStatus() == SiteRestockOrderStatus.DRAFT).toList();
        if (drafts.isEmpty()) return null;
        StringBuilder t = new StringBuilder("Restock review (").append(SiteShopHours.today()).append(")\n");
        for (SiteRestockOrderDto d : drafts) {
            t.append("• ").append(d.getSupplierName() == null ? "No supplier yet" : d.getSupplierName())
                    .append(": ").append(d.getLineCount()).append(" titles, ").append(d.getTotalCopies()).append(" copies\n");
        }
        t.append("\nApprove in Admin → Products desk → Restock.");
        return "https://wa.me/" + number + "?text=" + encode(t.toString());
    }

    // ── Helpers ──

    private Map<Long, Integer> soldLastWeek() {
        LocalDate today = SiteShopHours.today();
        Instant from = today.minusDays(LOOKBACK_DAYS - 1L).atStartOfDay(SiteShopHours.ZONE).toInstant();
        Instant to = today.plusDays(1).atStartOfDay(SiteShopHours.ZONE).toInstant();
        List<Long> saleIds = saleRepository.findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(from, to)
                .stream().filter(s -> s.getStatus() != SiteCounterSaleStatus.VOIDED)
                .map(SiteCounterSale::getId).toList();
        Map<Long, Integer> sold = new HashMap<>();
        if (saleIds.isEmpty()) return sold;
        for (SiteCounterSaleLine l : saleLineRepository.findBySaleIdIn(saleIds)) {
            sold.merge(l.getBookId(), l.getQuantity() == null ? 0 : l.getQuantity(), Integer::sum);
        }
        return sold;
    }

    /** Books already on an APPROVED order, or SENT in the last 3 days (stock not in yet) — don't order twice. */
    private Set<Long> booksOnOpenOrders() {
        Instant recent = Instant.now().minus(3, ChronoUnit.DAYS);
        List<Long> ids = new ArrayList<>();
        for (SiteRestockOrder o : repository.findByStatusInOrderByGeneratedAtDesc(
                List.of(SiteRestockOrderStatus.APPROVED, SiteRestockOrderStatus.SENT))) {
            if (o.getStatus() == SiteRestockOrderStatus.APPROVED
                    || (o.getSentAt() != null && o.getSentAt().isAfter(recent))) {
                ids.add(o.getId());
            }
        }
        Set<Long> out = new HashSet<>();
        if (ids.isEmpty()) return out;
        for (SiteRestockOrderLine l : lineRepository.findByRestockOrderIdIn(ids)) out.add(l.getBookId());
        return out;
    }

    /** The source for this supplier (preferred first), or the book's preferred source when the supplier has none. */
    private static SiteBookSource sourceFor(List<SiteBookSource> sources, Long supplierId) {
        if (sources.isEmpty()) return null;
        if (supplierId != null) {
            for (SiteBookSource s : sources) {
                if (supplierId.equals(s.getSupplierId())) return s;
            }
            return null;
        }
        return sources.stream().filter(SiteBookSource::isPreferred).findFirst().orElse(null);
    }

    private SiteRestockOrderDto toDto(SiteRestockOrder o, List<SiteRestockOrderLine> lines) {
        Map<Long, List<SiteBookSource>> sources = bookSourceService.byBook(
                lines.stream().map(SiteRestockOrderLine::getBookId).distinct().toList());
        return toDto(o, lines, sources, bookSourceService.supplierNames());
    }

    private SiteRestockOrderDto toDto(SiteRestockOrder o, List<SiteRestockOrderLine> lines,
                                      Map<Long, List<SiteBookSource>> sources, Map<Long, String> names) {
        SiteSupplier s = supplierService.findOrNull(o.getSupplierId());
        List<SiteRestockOrderLine> sorted = lines.stream()
                .sorted(Comparator.comparing(l -> l.getTitleSnapshot().toLowerCase(Locale.ROOT))).toList();
        int copies = sorted.stream().mapToInt(SiteRestockOrderLine::getOrderQty).sum();
        String wa = s == null || s.getWhatsappNumber() == null ? null
                : "https://wa.me/" + s.getWhatsappNumber() + "?text=" + encode(orderText(o, s, sorted, sources));
        return SiteRestockOrderDto.builder()
                .id(o.getId()).supplierId(o.getSupplierId())
                .supplierName(s == null ? null : s.getSupplierName())
                .supplierArea(s == null ? null : s.getMarketArea())
                .supplierHasWhatsapp(s != null && s.getWhatsappNumber() != null)
                .status(o.getStatus()).batchDate(o.getBatchDate()).generatedBy(o.getGeneratedBy())
                .generatedAt(o.getGeneratedAt()).approvedAt(o.getApprovedAt()).sentAt(o.getSentAt())
                .lineCount(sorted.size()).totalCopies(copies)
                .lines(sorted.stream().map(l -> {
                    List<SiteBookSource> bookSources = sources.getOrDefault(l.getBookId(), List.of());
                    SiteBookSource here = sourceFor(bookSources, o.getSupplierId());
                    return SiteRestockOrderLineDto.builder()
                            .id(l.getId()).bookId(l.getBookId()).title(l.getTitleSnapshot()).author(l.getAuthorSnapshot())
                            .isbn13(l.getIsbn13()).onHand(l.getOnHand()).soldLast7(l.getSoldLast7())
                            .suggestedQty(l.getSuggestedQty()).orderQty(l.getOrderQty())
                            .publisherName(here == null ? null : here.getPublisherName())
                            .lastUnitRate(here == null ? null : here.getLastUnitRate())
                            .sources(switchOptions(bookSources, names))
                            .build();
                }).toList())
                .supplierWhatsappUrl(wa)
                .build();
    }

    /** One option per supplier the ISBN has been bought from (preferred first, then most recent). */
    private static List<SiteRestockLineSourceDto> switchOptions(List<SiteBookSource> sources, Map<Long, String> names) {
        Map<Long, SiteRestockLineSourceDto> bySupplier = new LinkedHashMap<>();
        for (SiteBookSource src : sources) {
            if (src.getSupplierId() == null || !names.containsKey(src.getSupplierId())) continue;
            SiteRestockLineSourceDto existing = bySupplier.get(src.getSupplierId());
            if (existing != null) {
                if (src.isPreferred()) existing.setPreferred(true);
                continue;
            }
            bySupplier.put(src.getSupplierId(), SiteRestockLineSourceDto.builder()
                    .supplierId(src.getSupplierId()).supplierName(names.get(src.getSupplierId()))
                    .publisherName(src.getPublisherName()).lastUnitRate(src.getLastUnitRate())
                    .lastInvoiceDate(src.getLastInvoiceDate()).preferred(src.isPreferred())
                    .build());
        }
        return new ArrayList<>(bySupplier.values());
    }

    private String orderText(SiteRestockOrder o, SiteSupplier s, List<SiteRestockOrderLine> lines,
                             Map<Long, List<SiteBookSource>> sources) {
        StringBuilder t = new StringBuilder();
        t.append("Namaste").append(s.getContactName() == null ? "" : " " + s.getContactName()).append(",\n");
        t.append("Order from ").append(SHOP_NAME).append(" (").append(poNumber(o)).append("):\n\n");
        int n = 0;
        for (SiteRestockOrderLine l : lines) {
            if (n == 40) {
                t.append("…and ").append(lines.size() - 40).append(" more in the attached Excel sheet\n");
                break;
            }
            t.append(++n).append(". ").append(l.getTitleSnapshot());
            if (l.getIsbn13() != null) t.append(" (").append(l.getIsbn13()).append(')');
            SiteBookSource src = sourceFor(sources.getOrDefault(l.getBookId(), List.of()), o.getSupplierId());
            if (src != null && src.getPublisherName() != null) t.append(" — ").append(src.getPublisherName());
            t.append(" × ").append(l.getOrderQty()).append('\n');
        }
        t.append("\nExcel sheet attached. Please confirm availability. Thank you!");
        return t.toString();
    }

    private static String poNumber(SiteRestockOrder o) {
        return "PO-" + o.getBatchDate().toString().replace("-", "") + "-" + o.getId();
    }

    private static String supplierLabel(SiteSupplier s) {
        if (s == null) return "(no supplier chosen)";
        return s.getSupplierName() + (s.getMarketArea() == null ? "" : ", " + s.getMarketArea());
    }

    private static void cell(Row row, int col, String value, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(value);
        if (style != null) c.setCellStyle(style);
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private SiteRestockOrder find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Restock order not found: " + id));
    }

    private SiteRestockOrder requireStatus(Long id, SiteRestockOrderStatus status, String verb) {
        SiteRestockOrder o = find(id);
        if (o.getStatus() != status) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only " + status.name().toLowerCase(Locale.ROOT) + " orders can be " + verb);
        }
        return o;
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }
}

