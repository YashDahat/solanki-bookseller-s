package com.webappfoundation.site.engagement;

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

@RestController
@RequestMapping("/api/v1/admin/suggestions")
public class SiteAdminSuggestionController {

    private final SiteSuggestionService service;

    public SiteAdminSuggestionController(SiteSuggestionService service) {
        this.service = service;
    }

    @GetMapping
    public List<SiteSuggestion> list() {
        return service.adminList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SiteSuggestion create(@RequestBody SiteSuggestionInput input) {
        return service.create(input);
    }

    @PutMapping("/{id}")
    public SiteSuggestion update(@PathVariable Long id, @RequestBody SiteSuggestionInput input) {
        return service.update(id, input);
    }

    @PatchMapping("/{id}/status")
    public SiteSuggestion status(@PathVariable Long id, @RequestBody SiteSuggestionInput input) {
        return service.setStatus(id, input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }

    @PostMapping("/bulk-upload")
    public BulkUploadResult bulkUpload(@RequestParam("file") MultipartFile file) {
        return service.bulkImport(file);
    }
}
