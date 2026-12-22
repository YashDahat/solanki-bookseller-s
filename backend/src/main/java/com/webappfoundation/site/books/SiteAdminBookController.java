package com.webappfoundation.site.books;

import com.webappfoundation.dto.BulkUploadResult;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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

/** Admin book management + stock (ADMIN via /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/books")
public class SiteAdminBookController {

    private final SiteBookService service;

    public SiteAdminBookController(SiteBookService service) {
        this.service = service;
    }

    @GetMapping
    public List<SiteBookDto> list() {
        return service.adminList();
    }

    @GetMapping("/lookup")
    public List<SiteBookDto> lookup(@RequestParam(required = false) String q) {
        return service.lookup(q);
    }

    @GetMapping("/low-stock")
    public List<SiteBookDto> lowStock() {
        return service.lowStock();
    }

    @PostMapping("/stock/receive")
    public Map<String, Object> receive(@RequestBody SiteStockReceiveRequest request) {
        return service.receive(request);
    }

    /** Zero-Stock Master shelf sweep: confirm a live shelf count for a scanned/tapped book. */
    @PostMapping("/shelf-verify")
    public Map<String, Object> verifyShelf(@RequestBody SiteShelfVerifyRequest request) {
        return service.verifyShelf(request);
    }

    @GetMapping("/{id:\\d+}")
    public SiteBookDto get(@PathVariable Long id) {
        return service.adminGet(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SiteBookDto create(@RequestBody SiteBookUpsertRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public SiteBookDto update(@PathVariable Long id, @RequestBody SiteBookUpsertRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @PatchMapping("/{id}/shelf-status")
    public SiteBookDto shelfStatus(@PathVariable Long id, @RequestBody SiteShelfStatusRequest request) {
        return service.setShelfStatus(id, request == null ? null : request.getShelfStatus());
    }

    @PostMapping("/bulk-upload")
    public BulkUploadResult bulkUpload(@RequestParam("file") MultipartFile file) {
        return service.bulkImport(file);
    }
}
