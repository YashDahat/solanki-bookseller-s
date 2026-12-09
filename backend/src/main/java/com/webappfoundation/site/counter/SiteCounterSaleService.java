package com.webappfoundation.site.counter;

import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookRepository;
import com.webappfoundation.site.books.SiteBookService;
import com.webappfoundation.site.common.SiteShopHours;
import com.webappfoundation.site.common.SiteValidation;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Walk-in counter sales. Deliberately outside the order spine (no customer account, paid on the spot):
 * stock for tracked books is taken off atomically in the same transaction (all-or-nothing), prices come from
 * the DB, and payment goes through the {@link SiteCounterPaymentConfirmer} seam. An optional corridor discount
 * (0-30%) comes off the whole sale. Writes are audited (no PII).
 */
@Service
public class SiteCounterSaleService {

    private static final String SHOP_NAME = "Solanki Booksellers";
    private static final int MAX_QTY = 50;
    private static final int MAX_LINES = 50;
    private static final int MAX_DISCOUNT_PERCENT = 30;
    private static final DateTimeFormatter NUMBER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter RECEIPT_DATE = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH);

    private final SiteCounterSaleRepository saleRepository;
    private final SiteCounterSaleLineRepository lineRepository;
    private final SiteBookRepository bookRepository;
    private final SiteBookService bookService;
    private final AuditService auditService;
    private final SiteCounterPaymentConfirmer paymentConfirmer;

    public SiteCounterSaleService(SiteCounterSaleRepository saleRepository,
                                  SiteCounterSaleLineRepository lineRepository,
                                  SiteBookRepository bookRepository, SiteBookService bookService,
                                  AuditService auditService, List<SiteCounterPaymentConfirmer> confirmers) {
        this.saleRepository = saleRepository;
        this.lineRepository = lineRepository;
        this.bookRepository = bookRepository;
        this.bookService = bookService;
        this.auditService = auditService;
        this.paymentConfirmer = confirmers.stream().filter(c -> !c.manual()).findFirst()
                .orElse(confirmers.isEmpty() ? new SiteManualCounterPaymentConfirmer() : confirmers.get(0));
    }

    @Transactional
    public SiteCounterSaleDto create(Integer userId, SiteCounterSaleRequest req) {
        if (req == null || req.getItems() == null || req.getItems().isEmpty()) {
            throw bad("Add at least one book to the sale");
        }
        if (req.getItems().size() > MAX_LINES) throw bad("At most " + MAX_LINES + " lines per sale");
        Map<Long, Integer> wanted = new LinkedHashMap<>();
        for (SiteCounterSaleItemInput in : req.getItems()) {
            if (in == null || in.getBookId() == null) throw bad("Each item needs a bookId");
            if (in.getQuantity() == null || in.getQuantity() < 1 || in.getQuantity() > MAX_QTY) {
                throw bad("Quantity must be between 1 and " + MAX_QTY);
            }
            wanted.merge(in.getBookId(), in.getQuantity(), Integer::sum);
        }
        for (Integer q : wanted.values()) {
            if (q > MAX_QTY) throw bad("Quantity must be between 1 and " + MAX_QTY + " per book");
        }
        SiteCounterPaymentMethod method = parseMethod(req.getPaymentMethod());
        String phone = SiteValidation.trimToNull(req.getCustomerPhone());
        if (phone != null) {
            if (!SiteValidation.validMobile(phone)) throw bad("Enter a 10-digit mobile number starting with 6-9");
            phone = SiteValidation.normalisePhone(phone);
        }
        int discountPercent = req.getDiscountPercent() == null ? 0 : req.getDiscountPercent();
        if (discountPercent < 0 || discountPercent > MAX_DISCOUNT_PERCENT) {
            throw bad("Discount must be between 0 and " + MAX_DISCOUNT_PERCENT + " percent");
        }

        Map<Long, SiteBook> books = bookRepository.findByIdIn(wanted.keySet()).stream()
                .collect(Collectors.toMap(SiteBook::getId, Function.identity()));
        for (Long id : wanted.keySet()) {
            SiteBook b = books.get(id);
            if (b == null || !b.isActive()) throw bad("Book not available: " + id);
            if (b.trackedStock() && b.stockCount() < wanted.get(id)) {
                throw conflict("Only " + Math.max(b.stockCount(), 0) + " left of " + b.getTitle());
            }
        }

        // Take stock atomically (rolls back every line if any one comes up short).
        List<SiteCounterSaleLine> lines = new ArrayList<>();
        int subtotal = 0;
        for (Map.Entry<Long, Integer> e : wanted.entrySet()) {
            SiteBook b = books.get(e.getKey());
            int qty = e.getValue();
            boolean deducted = false;
            if (b.trackedStock()) {
                if (bookRepository.decrementIfAvailable(b.getId(), qty) == 0) {
                    Integer left = bookRepository.currentStock(b.getId());
                    throw conflict("Only " + Math.max(left == null ? 0 : left, 0) + " left of " + b.getTitle());
                }
                deducted = true;
            }
            int unit = b.getPriceRupees() == null ? 0 : b.getPriceRupees();
            subtotal += unit * qty;
            lines.add(SiteCounterSaleLine.builder()
                    .bookId(b.getId()).titleSnapshot(b.getTitle()).unitPriceRupees(unit).quantity(qty)
                    .stockDeducted(deducted)
                    .build());
        }
        int discount = (int) Math.round(subtotal * discountPercent / 100.0);
        int total = subtotal - discount;

        Instant now = Instant.now();
        String saleNumber = nextSaleNumber(now);
        paymentConfirmer.confirm(method, total, saleNumber);
        SiteCounterSale sale = saleRepository.save(SiteCounterSale.builder()
                .saleNumber(saleNumber).createdAt(now).createdByUserId(userId)
                .paymentMethod(method).status(SiteCounterSaleStatus.COMPLETED)
                .totalRupees(total).subtotalRupees(subtotal)
                .discountPercent(discountPercent).discountRupees(discount)
                .customerPhone(phone)
                .build());
        for (SiteCounterSaleLine l : lines) l.setSaleId(sale.getId());
        List<SiteCounterSaleLine> saved = lineRepository.saveAll(lines);
        auditService.record("SITE_COUNTER_SALE_CREATED", "SUCCESS", "SITE_COUNTER_SALE", String.valueOf(sale.getId()),
                "sale=" + saleNumber + " total=" + total + " subtotal=" + subtotal + " discountPct=" + discountPercent
                        + " method=" + method + " books=" + wanted.values().stream().mapToInt(Integer::intValue).sum());
        return toDto(sale, saved);
    }

    @Transactional
    public SiteCounterSaleDto voidSale(Long id, SiteCounterVoidRequest req) {
        String reason = req == null ? null : SiteValidation.trimToNull(req.getReason());
        if (reason == null || reason.length() > 200) throw bad("Give a reason (1-200 characters)");
        SiteCounterSale sale = saleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Counter sale not found: " + id));
        if (sale.getStatus() == SiteCounterSaleStatus.VOIDED) throw conflict("This sale is already voided");
        List<SiteCounterSaleLine> lines = lineRepository.findBySaleIdOrderByIdAsc(sale.getId());
        int restored = 0;
        for (SiteCounterSaleLine l : lines) {
            if (Boolean.TRUE.equals(l.getStockDeducted())) {
                restored += bookRepository.increment(l.getBookId(), l.getQuantity()) > 0 ? l.getQuantity() : 0;
            }
        }
        sale.setStatus(SiteCounterSaleStatus.VOIDED);
        sale.setVoidReason(reason);
        sale.setVoidedAt(Instant.now());
        SiteCounterSale saved = saleRepository.save(sale);
        auditService.record("SITE_COUNTER_SALE_VOIDED", "SUCCESS", "SITE_COUNTER_SALE", String.valueOf(id),
                "sale=" + sale.getSaleNumber() + " total=" + sale.getTotalRupees() + " restoredCopies=" + restored);
        return toDto(saved, lines);
    }

    public List<SiteCounterSaleDto> list(String date) {
        List<SiteCounterSale> sales = salesOn(parseDate(date));
        Map<Long, List<SiteCounterSaleLine>> lines = linesBySale(sales.stream().map(SiteCounterSale::getId).toList());
        return sales.stream().map(s -> toDto(s, lines.getOrDefault(s.getId(), List.of()))).toList();
    }

    public Map<String, Object> summary(String date) {
        LocalDate day = parseDate(date);
        List<SiteCounterSale> sales = salesOn(day);
        Map<Long, List<SiteCounterSaleLine>> lines = linesBySale(sales.stream().map(SiteCounterSale::getId).toList());
        int count = 0, booksSold = 0, total = 0, cash = 0, upi = 0, voided = 0, discounts = 0;
        Map<String, Integer> byTitle = new LinkedHashMap<>();
        for (SiteCounterSale s : sales) {
            if (s.getStatus() == SiteCounterSaleStatus.VOIDED) {
                voided++;
                continue;
            }
            count++;
            int t = s.getTotalRupees() == null ? 0 : s.getTotalRupees();
            total += t;
            discounts += s.getDiscountRupees() == null ? 0 : s.getDiscountRupees();
            if (s.getPaymentMethod() == SiteCounterPaymentMethod.CASH) cash += t;
            else upi += t;
            for (SiteCounterSaleLine l : lines.getOrDefault(s.getId(), List.of())) {
                booksSold += l.getQuantity();
                byTitle.merge(l.getTitleSnapshot(), l.getQuantity(), Integer::sum);
            }
        }
        List<Map<String, Object>> top = byTitle.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(5)
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("title", e.getKey());
                    m.put("quantity", e.getValue());
                    return m;
                })
                .toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", day.toString());
        out.put("salesCount", count);
        out.put("booksSold", booksSold);
        out.put("totalRupees", total);
        out.put("cashRupees", cash);
        out.put("upiRupees", upi);
        out.put("discountRupees", discounts);
        out.put("voidedCount", voided);
        out.put("topBooks", top);
        out.put("lowStock", bookService.lowStock());
        return out;
    }

    // ── Helpers ──

    private List<SiteCounterSale> salesOn(LocalDate day) {
        Instant from = day.atStartOfDay(SiteShopHours.ZONE).toInstant();
        Instant to = day.plusDays(1).atStartOfDay(SiteShopHours.ZONE).toInstant();
        return saleRepository.findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(from, to);
    }

    private Map<Long, List<SiteCounterSaleLine>> linesBySale(Collection<Long> saleIds) {
        if (saleIds.isEmpty()) return Map.of();
        return lineRepository.findBySaleIdIn(saleIds).stream()
                .collect(Collectors.groupingBy(SiteCounterSaleLine::getSaleId));
    }

    private String nextSaleNumber(Instant now) {
        String prefix = "CS-" + ZonedDateTime.ofInstant(now, SiteShopHours.ZONE).format(NUMBER_DATE) + "-";
        long n = saleRepository.countBySaleNumberStartingWith(prefix) + 1;
        String candidate = prefix + String.format("%04d", n);
        while (saleRepository.existsBySaleNumber(candidate)) {
            n++;
            candidate = prefix + String.format("%04d", n);
        }
        return candidate;
    }

    private SiteCounterSaleDto toDto(SiteCounterSale s, List<SiteCounterSaleLine> lines) {
        List<SiteCounterSaleLineDto> items = lines.stream()
                .sorted((a, b) -> Long.compare(a.getId() == null ? 0 : a.getId(), b.getId() == null ? 0 : b.getId()))
                .map(l -> SiteCounterSaleLineDto.builder()
                        .bookId(l.getBookId()).title(l.getTitleSnapshot())
                        .quantity(l.getQuantity()).unitPriceRupees(l.getUnitPriceRupees())
                        .build())
                .toList();
        return SiteCounterSaleDto.builder()
                .id(s.getId())
                .saleNumber(s.getSaleNumber())
                .createdAt(s.getCreatedAt())
                .paymentMethod(s.getPaymentMethod())
                .status(s.getStatus())
                .totalRupees(s.getTotalRupees())
                .subtotalRupees(s.getSubtotalRupees() == null ? s.getTotalRupees() : s.getSubtotalRupees())
                .discountPercent(s.getDiscountPercent() == null ? 0 : s.getDiscountPercent())
                .discountRupees(s.getDiscountRupees() == null ? 0 : s.getDiscountRupees())
                .customerPhone(s.getCustomerPhone())
                .voidReason(s.getVoidReason())
                .items(items)
                .receiptWhatsappUrl(receiptUrl(s, items))
                .build();
    }

    private String receiptUrl(SiteCounterSale s, List<SiteCounterSaleLineDto> items) {
        if (s.getCustomerPhone() == null) return null;
        StringBuilder t = new StringBuilder();
        t.append(SHOP_NAME).append(", Camp, Pune\n");
        t.append("Receipt ").append(s.getSaleNumber()).append('\n');
        t.append(ZonedDateTime.ofInstant(s.getCreatedAt(), SiteShopHours.ZONE).format(RECEIPT_DATE)).append("\n\n");
        for (SiteCounterSaleLineDto i : items) {
            t.append(i.getTitle()).append(" x").append(i.getQuantity()).append(" = ")
                    .append(inr(i.getUnitPriceRupees() * i.getQuantity())).append('\n');
        }
        int discount = s.getDiscountRupees() == null ? 0 : s.getDiscountRupees();
        if (discount > 0) {
            t.append("\nSubtotal: ").append(inr(s.getSubtotalRupees())).append('\n');
            t.append("Corridor discount (").append(s.getDiscountPercent()).append("%): -").append(inr(discount)).append('\n');
        }
        t.append("\nTotal: ").append(inr(s.getTotalRupees())).append(" (").append(s.getPaymentMethod()).append(")\n");
        if (s.getStatus() == SiteCounterSaleStatus.VOIDED) t.append("This sale was voided.\n");
        t.append("Thank you for shopping at ").append(SHOP_NAME).append("!");
        String text = URLEncoder.encode(t.toString(), StandardCharsets.UTF_8).replace("+", "%20");
        return "https://wa.me/91" + s.getCustomerPhone() + "?text=" + text;
    }

    /** ₹ with Indian digit grouping (₹1,25,000). */
    static String inr(Integer amount) {
        long v = amount == null ? 0 : amount;
        boolean neg = v < 0;
        String d = Long.toString(Math.abs(v));
        String out;
        if (d.length() <= 3) {
            out = d;
        } else {
            String last3 = d.substring(d.length() - 3);
            String rest = d.substring(0, d.length() - 3);
            StringBuilder sb = new StringBuilder();
            while (rest.length() > 2) {
                sb.insert(0, "," + rest.substring(rest.length() - 2));
                rest = rest.substring(0, rest.length() - 2);
            }
            sb.insert(0, rest);
            out = sb + "," + last3;
        }
        return (neg ? "-" : "") + "₹" + out;
    }

    private static LocalDate parseDate(String raw) {
        String d = SiteValidation.trimToNull(raw);
        if (d == null) return SiteShopHours.today();
        try {
            return LocalDate.parse(d);
        } catch (DateTimeParseException e) {
            throw bad("date must be YYYY-MM-DD");
        }
    }

    private static SiteCounterPaymentMethod parseMethod(String raw) {
        String m = SiteValidation.trimToNull(raw);
        if (m == null) throw bad("Choose CASH or UPI");
        try {
            return SiteCounterPaymentMethod.valueOf(m.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw bad("paymentMethod must be CASH or UPI");
        }
    }

    private static ResponseStatusException bad(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }

    private static ResponseStatusException conflict(String msg) {
        return new ResponseStatusException(HttpStatus.CONFLICT, msg);
    }
}
