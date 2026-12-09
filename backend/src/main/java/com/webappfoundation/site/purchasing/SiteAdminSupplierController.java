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

/** Suppliers + book-to-supplier links (ADMIN via /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/suppliers")
public class SiteAdminSupplierController {

    private final SiteSupplierService service;

    public SiteAdminSupplierController(SiteSupplierService service) {
        this.service = service;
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

    @DeleteMapping("/{id:\\d+}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @GetMapping("/assignments")
    public List<Map<String, Object>> assignments() {
        return service.assignments();
    }

    @PutMapping("/assignments")
    public Map<String, Object> assign(@RequestBody SiteSupplierAssignRequest request) {
        return Map.of("changed", service.assign(request));
    }

    @PostMapping("/bulk-upload")
    public BulkUploadResult bulkUpload(@RequestParam("file") MultipartFile file) {
        return service.bulkImport(file);
    }
}
