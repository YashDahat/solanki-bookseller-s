package com.webappfoundation.site.purchasing;

import com.webappfoundation.dto.BulkUploadResult;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.service.SpreadsheetParser;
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
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Unique invoice ID registry + duplicate ingestion blocker. Every intake bill with a bill number gets a ledger row:
 * STAGED while it is verified, PROCESSED once its stock is added. A new scan whose (supplier, invoice number)
 * matches a PROCESSED row is FLAGGED and can never be committed, so stock is never added twice for one bill.
 */
@Service
public class SiteInvoiceRegistryService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final BigDecimal MAX_TOTAL = BigDecimal.valueOf(100_000_000L);
    private static final List<DateTimeFormatter> IMPORT_DATES = List.of(
            DateTimeFormatter.ofPattern("d/M/yyyy"), DateTimeFormatter.ofPattern("d-M-yyyy"),
            DateTimeFormatter.ofPattern("d.M.yyyy"), DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.ENGLISH));

    private final SiteInvoiceRegistryRepository repository;
    private final SiteSupplierService supplierService;
    private final SiteSupplierRepository supplierRepository;
    private final AuditService auditService;
    private final SpreadsheetParser spreadsheetParser;

    public SiteInvoiceRegistryService(SiteInvoiceRegistryRepository repository, SiteSupplierService supplierService,
                                      SiteSupplierRepository supplierRepository, AuditService auditService, SpreadsheetParser spreadsheetParser) {
        this.repository = repository;
        this.supplierService = supplierService;
        this.supplierRepository = supplierRepository;
        this.auditService = auditService;
        this.spreadsheetParser = spreadsheetParser;
    }

    public List<SiteInvoiceRegistryDto> list() {
        return repository.findAllByOrderByScannedAtDesc().stream().map(this::toDto).toList();
    }

    /** Registry rows keyed by intake bill id. */
    public Map<Long, SiteInvoiceRegistryEntry> byPurchaseInvoice(Collection<Long> purchaseInvoiceIds) {
        if (purchaseInvoiceIds == null || purchaseInvoiceIds.isEmpty()) return Map.of();
        return repository.findByPurchaseInvoiceIdIn(purchaseInvoiceIds).stream()
                .collect(Collectors.toMap(SiteInvoiceRegistryEntry::getPurchaseInvoiceId, Function.identity(), (a, b) -> a));
    }

    /** Live check: is this (supplier, bill number) already added to stock? Excludes the bill's own row. */
    public Optional<SiteInvoiceDuplicateDto> check(String billNumber, Long supplierId, String distributorName,
                                                   Long excludePurchaseInvoiceId) {
        String key = invoiceKey(billNumber);
        if (key == null) return Optional.empty();
        Identity who = identity(supplierId, distributorName);
        return findProcessed(key, who, excludePurchaseInvoiceId).map(this::toDuplicate);
    }

    /** The bill already processed that this intake bill duplicates (live, so a twin committed later shows up too). */
    public Optional<SiteInvoiceDuplicateDto> duplicateOf(SitePurchaseInvoice inv) {
        if (inv == null || inv.getStatus() != SitePurchaseInvoiceStatus.DRAFT) return Optional.empty();
        return check(inv.getBillNumber(), inv.getSupplierId(), inv.getDistributorName(), inv.getId());
    }

    /**
     * Called whenever a draft is saved (Gemini read, typed, spreadsheet, scan). Keeps the bill's ledger row in step:
     * STAGED, or FLAGGED when it matches a processed bill. No bill number → no row (nothing to match on).
     */
    @Transactional
    public Optional<SiteInvoiceDuplicateDto> stage(SitePurchaseInvoice inv, List<SitePurchaseInvoiceLine> lines) {
        SiteInvoiceRegistryEntry row = repository.findFirstByPurchaseInvoiceId(inv.getId()).orElse(null);
        String key = invoiceKey(inv.getBillNumber());
        if (key == null) {
            if (row != null && row.getStatus() != SiteInvoiceRegistryStatus.PROCESSED) repository.delete(row);
            return Optional.empty();
        }
        Identity who = identity(inv.getSupplierId(), inv.getDistributorName());
        Optional<SiteInvoiceRegistryEntry> original = findProcessed(key, who, inv.getId());
        Instant now = Instant.now();
        boolean wasFlagged = row != null && row.getStatus() == SiteInvoiceRegistryStatus.FLAGGED
                && Objects.equals(row.getInvoiceKey(), key);
        if (row == null) {
            row = SiteInvoiceRegistryEntry.builder().purchaseInvoiceId(inv.getId()).scannedAt(now).entrySource("INTAKE").build();
        }
        fill(row, inv, lines, key, who);
        row.setStatus(original.isPresent() ? SiteInvoiceRegistryStatus.FLAGGED : SiteInvoiceRegistryStatus.STAGED);
        row.setDuplicateOfId(original.map(SiteInvoiceRegistryEntry::getId).orElse(null));
        row.setUpdatedAt(now);
        SiteInvoiceRegistryEntry saved = repository.save(row);
        if (original.isPresent() && !wasFlagged) {
            auditService.record("SITE_INVOICE_DUPLICATE_FLAGGED", "SUCCESS", "SITE_PURCHASE_INVOICE",
                    String.valueOf(inv.getId()), "registry=" + saved.getId() + " original=" + original.get().getId()
                            + " originalBill=" + original.get().getPurchaseInvoiceId());
        }
        return original.map(this::toDuplicate);
    }

    /** Commit gate: throws 409 when the bill was already added to stock. */
    public void assertNotDuplicate(SitePurchaseInvoice inv) {
        Optional<SiteInvoiceDuplicateDto> dup = duplicateOf(inv);
        if (dup.isEmpty()) return;
        SiteInvoiceDuplicateDto d = dup.get();
        auditService.record("SITE_INVOICE_DUPLICATE_BLOCKED", "DENIED", "SITE_PURCHASE_INVOICE",
                String.valueOf(inv.getId()), "registry=" + d.getRegistryId() + " originalBill=" + d.getOriginalInvoiceId());
        throw new ResponseStatusException(HttpStatus.CONFLICT, message(d));
    }

    /** After a successful commit: the bill's row becomes PROCESSED; open drafts of the same bill become FLAGGED. */
    @Transactional
    public void markProcessed(SitePurchaseInvoice inv, List<SitePurchaseInvoiceLine> lines) {
        String key = invoiceKey(inv.getBillNumber());
        if (key == null) return;
        Identity who = identity(inv.getSupplierId(), inv.getDistributorName());
        Instant now = Instant.now();
        SiteInvoiceRegistryEntry row = repository.findFirstByPurchaseInvoiceId(inv.getId())
                .orElseGet(() -> SiteInvoiceRegistryEntry.builder().purchaseInvoiceId(inv.getId())
                        .scannedAt(inv.getCreatedAt() == null ? now : inv.getCreatedAt()).entrySource("INTAKE").build());
        fill(row, inv, lines, key, who);
        row.setStatus(SiteInvoiceRegistryStatus.PROCESSED);
        row.setDuplicateOfId(null);
        row.setProcessedAt(inv.getCommittedAt() == null ? now : inv.getCommittedAt());
        row.setUpdatedAt(now);
        SiteInvoiceRegistryEntry saved = repository.save(row);
        int flagged = 0;
        for (SiteInvoiceRegistryEntry twin : repository.findByInvoiceKeyAndStatus(key, SiteInvoiceRegistryStatus.STAGED)) {
            if (twin.getId().equals(saved.getId()) || !who.matches(twin)) continue;
            twin.setStatus(SiteInvoiceRegistryStatus.FLAGGED);
            twin.setDuplicateOfId(saved.getId());
            twin.setUpdatedAt(now);
            repository.save(twin);
            flagged++;
        }
        auditService.record("SITE_INVOICE_REGISTERED", "SUCCESS", "SITE_INVOICE_REGISTRY", String.valueOf(saved.getId()),
                "bill=" + inv.getId() + " openTwinsFlagged=" + flagged);
    }

    /** A discarded draft: its STAGED row goes; a FLAGGED row stays as the record of the blocked duplicate scan. */
    @Transactional
    public void onDiscard(SitePurchaseInvoice inv) {
        repository.findFirstByPurchaseInvoiceId(inv.getId()).ifPresent(row -> {
            if (row.getStatus() == SiteInvoiceRegistryStatus.STAGED) {
                repository.delete(row);
            } else if (row.getStatus() == SiteInvoiceRegistryStatus.FLAGGED) {
                row.setUpdatedAt(Instant.now());
                repository.save(row);
            }
        });
    }

    /**
     * Columns: invoice_id (or invoiceid / billnumber / invoiceno), supplier_name (or supplier / distributor),
     * invoice_date, total_amount (or total), line_count (or lines). Registers bills already taken in on paper as
     * PROCESSED so a later scan of them is blocked. A number already registered for that supplier is skipped.
     */
    @Transactional
    public BulkUploadResult bulkImport(MultipartFile file) {
        BulkUploadResult result = BulkUploadResult.builder().build();
        List<Map<String, String>> rows = spreadsheetParser.parse(file);
        int rowNum = 1;
        for (Map<String, String> r : rows) {
            rowNum++;
            String bill = first(r, "invoice_id", "invoiceid", "billnumber", "bill_number", "invoiceno", "invoice_no");
            String supplierName = first(r, "supplier_name", "suppliername", "supplier", "distributor", "distributorname");
            String key = invoiceKey(bill);
            if (key == null) {
                result.addError(rowNum, "invoice_id is required");
                continue;
            }
            if (bill.trim().length() > 40) {
                result.addError(rowNum, "invoice_id max 40 characters");
                continue;
            }
            if (supplierName == null || supplierName.length() > 120) {
                result.addError(rowNum, "supplier_name is required (up to 120 characters)");
                continue;
            }
            LocalDate date = null;
            String rawDate = first(r, "invoice_date", "invoicedate", "billdate", "date");
            if (rawDate != null) {
                date = parseDate(rawDate);
                if (date == null || date.isAfter(LocalDate.now(IST).plusDays(1))) {
                    result.addError(rowNum, "invoice_date must be a past date like 2026-12-01");
                    continue;
                }
            }
            BigDecimal total = null;
            String rawTotal = first(r, "total_amount", "totalamount", "total", "amount");
            if (rawTotal != null) {
                total = decimal(rawTotal);
                if (total == null || total.signum() < 0 || total.compareTo(MAX_TOTAL) > 0) {
                    result.addError(rowNum, "total_amount must be between 0 and 10,00,00,000");
                    continue;
                }
            }
            Integer lineCount = null;
            String rawLines = first(r, "line_count", "linecount", "lines");
            if (rawLines != null) {
                lineCount = SiteValidation.parseInt(rawLines);
                if (lineCount == null || lineCount < 0 || lineCount > 1000) {
                    result.addError(rowNum, "line_count must be 0-1000");
                    continue;
                }
            }
            Long supplierId = supplierRepository.findFirstBySupplierNameIgnoreCase(supplierName)
                    .map(SiteSupplier::getId).orElse(null);
            Identity who = identity(supplierId, supplierName);
            if (findProcessed(key, who, null).isPresent()) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            Instant now = Instant.now();
            repository.save(SiteInvoiceRegistryEntry.builder()
                    .invoiceId(bill.trim()).invoiceKey(key).supplierId(supplierId).supplierName(supplierName)
                    .supplierKey(who.supplierKey).distributorKey(who.distributorKey).invoiceDate(date)
                    .totalAmount(total == null ? null : total.setScale(2, RoundingMode.HALF_UP)).lineCount(lineCount)
                    .scannedAt(now).processedAt(now).status(SiteInvoiceRegistryStatus.PROCESSED)
                    .entrySource("IMPORT").updatedAt(now).build());
            result.setCreated(result.getCreated() + 1);
        }
        auditService.record("SITE_INVOICE_REGISTRY_BULK_IMPORT", "SUCCESS", "SITE_INVOICE_REGISTRY", null,
                "created=" + result.getCreated() + " skipped=" + result.getSkipped() + " failed=" + result.getFailed());
        return result;
    }

    /** "Duplicate Invoice Detected: Invoice #X from Y was already ingested on D with N line items. ..." */
    public static String message(SiteInvoiceDuplicateDto d) {
        StringBuilder sb = new StringBuilder("Duplicate Invoice Detected: Invoice #").append(d.getInvoiceId());
        if (d.getSupplierName() != null) sb.append(" from ").append(d.getSupplierName());
        sb.append(" was already ingested");
        if (d.getIngestedAt() != null) sb.append(" on ").append(SHOWN.format(d.getIngestedAt().atZone(IST)));
        if (d.getLineCount() != null) sb.append(" with ").append(d.getLineCount()).append(d.getLineCount() == 1 ? " line item" : " line items");
        return sb.append(". Stock will not be added twice.").toString();
    }

    // ── Helpers ──

    /** Upper-case letters and digits only: "IBD/26-104 " → "IBD26104". */
    public static String invoiceKey(String raw) {
        String t = SiteValidation.trimToNull(raw);
        if (t == null) return null;
        String k = t.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (k.isEmpty()) return null;
        return k.length() > 40 ? k.substring(0, 40) : k;
    }

    /** Lower-case letters and digits of a supplier / distributor name, ignoring a "(demo)" tag and "pvt ltd" suffixes. */
    public static String nameKey(String raw) {
        String t = SiteValidation.trimToNull(raw);
        if (t == null) return null;
        String k = t.toLowerCase(Locale.ROOT)
                .replace("(demo)", "")
                .replaceAll("\\b(pvt|private|ltd|limited|llp|m/s)\\b\\.?", "")
                .replaceAll("[^a-z0-9]", "");
        if (k.isEmpty()) return null;
        return k.length() > 120 ? k.substring(0, 120) : k;
    }

    private Optional<SiteInvoiceRegistryEntry> findProcessed(String key, Identity who, Long excludePurchaseInvoiceId) {
        return repository.findByInvoiceKeyAndStatus(key, SiteInvoiceRegistryStatus.PROCESSED).stream()
                .filter(e -> excludePurchaseInvoiceId == null || !excludePurchaseInvoiceId.equals(e.getPurchaseInvoiceId()))
                .filter(who::matches)
                .min(Comparator.comparing(SiteInvoiceRegistryEntry::getProcessedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())));
    }

    private Identity identity(Long supplierId, String distributorName) {
        SiteSupplier s = supplierService.findOrNull(supplierId);
        return new Identity(s == null ? null : s.getId(), s == null ? null : s.getSupplierName(),
                nameKey(s == null ? null : s.getSupplierName()), nameKey(distributorName),
                SiteValidation.trimToNull(distributorName));
    }

    private void fill(SiteInvoiceRegistryEntry row, SitePurchaseInvoice inv, List<SitePurchaseInvoiceLine> lines,
                      String key, Identity who) {
        String bill = inv.getBillNumber().trim();
        row.setInvoiceId(bill.length() > 40 ? bill.substring(0, 40) : bill);
        row.setInvoiceKey(key);
        row.setSupplierId(who.supplierId);
        String name = who.supplierName != null ? who.supplierName : who.distributorName;
        row.setSupplierName(name == null ? null : (name.length() > 120 ? name.substring(0, 120) : name));
        row.setSupplierKey(who.supplierKey);
        row.setDistributorKey(who.distributorKey);
        row.setInvoiceDate(inv.getBillDate());
        List<SitePurchaseInvoiceLine> ls = lines == null ? List.of() : lines;
        row.setLineCount(ls.size());
        BigDecimal total = null;
        for (SitePurchaseInvoiceLine l : ls) {
            if (l.getNetValue() != null) total = total == null ? l.getNetValue() : total.add(l.getNetValue());
        }
        row.setTotalAmount(total == null ? null : total.setScale(2, RoundingMode.HALF_UP));
    }

    private SiteInvoiceDuplicateDto toDuplicate(SiteInvoiceRegistryEntry e) {
        return SiteInvoiceDuplicateDto.builder()
                .registryId(e.getId()).originalInvoiceId(e.getPurchaseInvoiceId()).invoiceId(e.getInvoiceId())
                .supplierName(e.getSupplierName()).invoiceDate(e.getInvoiceDate())
                .ingestedAt(e.getProcessedAt() != null ? e.getProcessedAt() : e.getScannedAt())
                .lineCount(e.getLineCount()).totalAmount(e.getTotalAmount())
                .build();
    }

    private SiteInvoiceRegistryDto toDto(SiteInvoiceRegistryEntry e) {
        return SiteInvoiceRegistryDto.builder()
                .id(e.getId()).invoiceId(e.getInvoiceId()).supplierId(e.getSupplierId()).supplierName(e.getSupplierName())
                .invoiceDate(e.getInvoiceDate()).totalAmount(e.getTotalAmount()).lineCount(e.getLineCount())
                .scannedAt(e.getScannedAt()).processedAt(e.getProcessedAt()).status(e.getStatus())
                .purchaseInvoiceId(e.getPurchaseInvoiceId()).duplicateOfId(e.getDuplicateOfId())
                .entrySource(e.getEntrySource())
                .build();
    }

    private static LocalDate parseDate(String raw) {
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            for (DateTimeFormatter f : IMPORT_DATES) {
                try {
                    return LocalDate.parse(raw.trim(), f);
                } catch (DateTimeParseException ignored) {
                    // next layout
                }
            }
        }
        return null;
    }

    private static BigDecimal decimal(String raw) {
        String s = raw.replaceAll("[^0-9.\\-]", "");
        if (s.isEmpty()) return null;
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String first(Map<String, String> row, String... keys) {
        for (String k : keys) {
            String v = SiteValidation.trimToNull(row.get(k));
            if (v != null) return v;
        }
        return null;
    }

    /** Who a bill is from, for the composite (supplier, invoice number) match. */
    private static final class Identity {
        private final Long supplierId;
        private final String supplierName;
        private final String supplierKey;
        private final String distributorKey;
        private final String distributorName;

        private Identity(Long supplierId, String supplierName, String supplierKey, String distributorKey,
                         String distributorName) {
            this.supplierId = supplierId;
            this.supplierName = supplierName;
            this.supplierKey = supplierKey;
            this.distributorKey = distributorKey;
            this.distributorName = distributorName;
        }

        private boolean anonymous() {
            return supplierId == null && supplierKey == null && distributorKey == null;
        }

        /** Same supplier record, or the same supplier/distributor name on either side; two unknown senders also match. */
        private boolean matches(SiteInvoiceRegistryEntry e) {
            if (supplierId != null && supplierId.equals(e.getSupplierId())) return true;
            Set<String> mine = new HashSet<>();
            if (supplierKey != null) mine.add(supplierKey);
            if (distributorKey != null) mine.add(distributorKey);
            if (e.getSupplierKey() != null && mine.contains(e.getSupplierKey())) return true;
            if (e.getDistributorKey() != null && mine.contains(e.getDistributorKey())) return true;
            boolean theirsAnonymous = e.getSupplierId() == null && e.getSupplierKey() == null && e.getDistributorKey() == null;
            return anonymous() && theirsAnonymous;
        }
    }
}
