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

/** Per-ISBN publisher / distributor directory (ADMIN via /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/book-sources")
public class SiteAdminBookSourceController {

    private final SiteBookSourceService service;

    public SiteAdminBookSourceController(SiteBookSourceService service) {
        this.service = service;
    }

    @GetMapping
    public List<SiteBookSourceDto> list(@RequestParam(value = "bookId", required = false) Long bookId) {
        return service.list(bookId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SiteBookSourceDto create(@RequestBody SiteBookSourceRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id:\\d+}")
    public SiteBookSourceDto update(@PathVariable Long id, @RequestBody SiteBookSourceRequest request) {
        return service.update(id, request);
    }

    @PostMapping("/{id:\\d+}/preferred")
    public SiteBookSourceDto prefer(@PathVariable Long id) {
        return service.prefer(id);
    }

    @DeleteMapping("/{id:\\d+}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @PostMapping("/bulk-upload")
    public BulkUploadResult bulkUpload(@RequestParam("file") MultipartFile file) {
        return service.bulkImport(file);
    }
}
