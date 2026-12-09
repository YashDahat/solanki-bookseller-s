package com.webappfoundation.site.requests;

import com.webappfoundation.dto.BulkUploadResult;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Admin side of Ask Anand (ADMIN via /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/reader-requests")
public class SiteAdminReaderRequestController {

    private final SiteReaderRequestService service;

    public SiteAdminReaderRequestController(SiteReaderRequestService service) {
        this.service = service;
    }

    @GetMapping
    public List<SiteReaderRequestDto> list(@RequestParam(required = false) String status,
                                           @RequestParam(required = false) String type) {
        SiteRequestType t = null;
        if (type != null && !type.isBlank()) {
            try {
                t = SiteRequestType.valueOf(type.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown type: " + type);
            }
        }
        return service.adminList(status, t);
    }

    @GetMapping("/{id}")
    public SiteReaderRequestDto get(@PathVariable Long id) {
        return service.adminGet(id);
    }

    @PutMapping("/{id}/reply")
    public SiteReaderRequestDto reply(@PathVariable Long id, @RequestBody SiteReplyRequest request) {
        return service.reply(id, request);
    }

    @PostMapping("/bulk-upload")
    public BulkUploadResult bulkUpload(@RequestParam("file") MultipartFile file) {
        return service.bulkReply(file);
    }
}
