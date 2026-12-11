package com.webappfoundation.site.purchasing;

import com.webappfoundation.dto.BulkUploadResult;
import com.webappfoundation.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Distributor bill intake + Gemini bill reading + verification + one-tap stock commit (ADMIN via /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/purchase-invoices")
public class SiteAdminPurchaseInvoiceController {

    private final SitePurchaseInvoiceService service;

    public SiteAdminPurchaseInvoiceController(SitePurchaseInvoiceService service) {
        this.service = service;
    }

    @GetMapping
    public List<SitePurchaseInvoiceDto> list() {
        return service.list();
    }

    @GetMapping("/{id:\\d+}")
    public SitePurchaseInvoiceDto get(@PathVariable Long id) {
        return service.get(id);
    }

    /** Is Gemini bill reading switched on (GEMINI_API_KEY set)? Never returns the key. */
    @GetMapping("/ai-status")
    public SiteInvoiceAiStatusDto aiStatus() {
        return service.aiStatus();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SitePurchaseInvoiceDto create(@CurrentUser Integer userId, @RequestBody SitePurchaseInvoiceRequest request) {
        return service.create(userId, request);
    }

    /** Photo/PDF of a distributor bill -> Gemini -> JSON -> a DRAFT bill ready to verify. */
    @PostMapping("/extract")
    @ResponseStatus(HttpStatus.CREATED)
    public SitePurchaseInvoiceDto extract(@CurrentUser Integer userId, @RequestParam("file") MultipartFile file,
                                          @RequestParam(value = "supplierId", required = false) Long supplierId) {
        return service.extract(userId, file, supplierId);
    }

    @PutMapping("/{id:\\d+}")
    public SitePurchaseInvoiceDto update(@PathVariable Long id, @RequestBody SitePurchaseInvoiceRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id:\\d+}/commit")
    public SitePurchaseInvoiceDto commit(@PathVariable Long id) {
        return service.commit(id);
    }

    @PostMapping("/{id:\\d+}/discard")
    public SitePurchaseInvoiceDto discard(@PathVariable Long id) {
        return service.discard(id);
    }

    @PostMapping("/bulk-upload")
    public BulkUploadResult bulkUpload(@CurrentUser Integer userId, @RequestParam("file") MultipartFile file) {
        return service.bulkImport(userId, file);
    }
}
