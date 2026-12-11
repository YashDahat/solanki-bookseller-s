package com.webappfoundation.site.purchasing;

import com.webappfoundation.dto.BulkUploadResult;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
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
import java.util.Map;

/** Suppliers + book-to-supplier links (ADMIN via /api/v1/admin/**). Kept in step with the book source directory. */
@RestController
@RequestMapping("/api/v1/admin/suppliers")
public class SiteAdminSupplierController {

    private final SiteSupplierService service;
    private final SiteBookSourceService bookSourceService;

    public SiteAdminSupplierController(SiteSupplierService service, SiteBookSourceService bookSourceService) {
        this.service = service;
        this.bookSourceService = bookSourceService;
    }

    @GetMapping
    public List<SiteSupplierDto> list() {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SiteSupplierDto create(@RequestBody SiteSupplierRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id:\\d+}")
    public SiteSupplierDto update(@PathVariable Long id, @RequestBody SiteSupplierRequest request) {
        return service.update(id, request);
    }

    /** Book sources pointing at this supplier are kept as distributor-name history, then the supplier is removed. */
    @DeleteMapping("/{id:\\d+}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.find(id);
        bookSourceService.detachSupplier(id);
        service.delete(id);
    }

    @GetMapping("/assignments")
    public List<Map<String, Object>> assignments() {
        return service.assignments();
    }

    /**
     * Picking a restock supplier by hand also makes it the preferred source of each book (source created if new);
     * unlinking clears the preferred source so the book shows as unassigned.
     */
    @PutMapping("/assignments")
    public Map<String, Object> assign(@RequestBody SiteSupplierAssignRequest request) {
        int changed = service.assign(request);
        if (request.getSupplierId() != null) {
            for (Long bookId : request.getBookIds()) bookSourceService.ensureForSupplier(bookId, request.getSupplierId(), true);
        } else {
            bookSourceService.clearPreferred(request.getBookIds());
        }
        return Map.of("changed", changed);
    }

    @PostMapping("/bulk-upload")
    public BulkUploadResult bulkUpload(@RequestParam("file") MultipartFile file) {
        return service.bulkImport(file);
    }
}
