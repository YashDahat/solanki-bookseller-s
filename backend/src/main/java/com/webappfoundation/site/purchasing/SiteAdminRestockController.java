package com.webappfoundation.site.purchasing;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Restock purchase orders: generate, review, switch supplier, approve, export, send (ADMIN via /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/restock-orders")
public class SiteAdminRestockController {

    private final SiteRestockService service;

    public SiteAdminRestockController(SiteRestockService service) {
        this.service = service;
    }

    @GetMapping
    public List<SiteRestockOrderDto> list() {
        return service.list();
    }

    @PostMapping("/generate")
    public List<SiteRestockOrderDto> generate() {
        return service.generate("MANUAL");
    }

    @PutMapping("/{id:\\d+}/lines")
    public SiteRestockOrderDto lines(@PathVariable Long id, @RequestBody SiteRestockLinesRequest request) {
        return service.updateLines(id, request);
    }

    @PostMapping("/{id:\\d+}/lines/{lineId:\\d+}/move")
    public List<SiteRestockOrderDto> move(@PathVariable Long id, @PathVariable Long lineId,
                                          @RequestBody SiteRestockMoveRequest request) {
        return service.moveLine(id, lineId, request);
    }

    @PostMapping("/{id:\\d+}/approve")
    public SiteRestockOrderDto approve(@PathVariable Long id) {
        return service.approve(id);
    }

    @PostMapping("/{id:\\d+}/sent")
    public SiteRestockOrderDto sent(@PathVariable Long id) {
        return service.markSent(id);
    }

    @PostMapping("/{id:\\d+}/cancel")
    public SiteRestockOrderDto cancel(@PathVariable Long id) {
        return service.cancel(id);
    }

    @GetMapping("/{id:\\d+}/xlsx")
    public ResponseEntity<byte[]> xlsx(@PathVariable Long id) {
        byte[] body = service.xlsx(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(service.fileName(id)).build().toString())
                .body(body);
    }
}
