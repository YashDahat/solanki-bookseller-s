package com.webappfoundation.site.books;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Admin read of book-order details (pickup slot / delivery PIN / WhatsApp / gift note). */
@RestController
@RequestMapping("/api/v1/admin/book-orders")
public class SiteAdminBookOrderController {

    private final SiteBookOrderService service;

    public SiteAdminBookOrderController(SiteBookOrderService service) {
        this.service = service;
    }

    @GetMapping("/details")
    public List<SiteBookOrderDetailDto> recent() {
        return service.recentForAdmin();
    }

    @GetMapping("/{orderId}/details")
    public SiteBookOrderDetailDto details(@PathVariable Long orderId) {
        return service.detailsForAdmin(orderId);
    }
}
