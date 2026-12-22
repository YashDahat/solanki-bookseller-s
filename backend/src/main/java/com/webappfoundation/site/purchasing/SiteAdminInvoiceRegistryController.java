package com.webappfoundation.site.purchasing;

import com.webappfoundation.dto.BulkUploadResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Unique invoice ID registry (ADMIN via /api/v1/admin/**): ledger, live duplicate check, bulk import of past bills. */
@RestController
@RequestMapping("/api/v1/admin/invoice-registry")
public class SiteAdminInvoiceRegistryController {

    private final SiteInvoiceRegistryService service;

    public SiteAdminInvoiceRegistryController(SiteInvoiceRegistryService service) {
        this.service = service;
    }

    @GetMapping
    public List<SiteInvoiceRegistryDto> list() {
        return service.list();
    }

    /** Has this supplier's bill number already been added to stock? {duplicate: null | {...}, message}. */
    @GetMapping("/check")
    public Map<String, Object> check(@RequestParam("billNumber") String billNumber,
                                     @RequestParam(value = "supplierId", required = false) Long supplierId,
                                     @RequestParam(value = "distributorName", required = false) String distributorName,
                                     @RequestParam(value = "invoiceId", required = false) Long invoiceId) {
        Optional<SiteInvoiceDuplicateDto> dup = service.check(billNumber, supplierId, distributorName, invoiceId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("duplicate", dup.orElse(null));
        out.put("message", dup.map(SiteInvoiceRegistryService::message).orElse(null));
        return out;
    }

    @PostMapping("/bulk-upload")
    public BulkUploadResult bulkUpload(@RequestParam("file") MultipartFile file) {
        return service.bulkImport(file);
    }
}
