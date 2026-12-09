package com.webappfoundation.site.books;

import com.webappfoundation.dto.QuoteResponse;
import com.webappfoundation.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

/** Book checkout with order details (signed-in), quote preview, details read, and public pickup options. */
@RestController
public class SiteBookOrderController {

    private final SiteBookOrderService service;

    public SiteBookOrderController(SiteBookOrderService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/public/book-orders/pickup-options")
    public Map<String, Object> pickupOptions() {
        return service.pickupOptions();
    }

    /** Validate the details form without placing anything → {valid, errors{field:msg}}. */
    @PostMapping("/api/v1/book-orders/validate")
    public Map<String, Object> validate(@CurrentUser Integer userId, @RequestBody SiteBookOrderRequest request) {
        Map<String, String> errors = service.validate(userId, request, request != null && request.getItems() != null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("valid", errors.isEmpty());
        out.put("errors", errors);
        return out;
    }

    @PostMapping("/api/v1/book-orders/quote")
    public QuoteResponse quote(@CurrentUser Integer userId, @RequestBody SiteBookOrderRequest request) {
        requireUser(userId);
        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Your bag is empty");
        }
        return service.quote(userId, request.getItems(), request.getFulfilment());
    }

    @PostMapping("/api/v1/book-orders")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> place(@CurrentUser Integer userId, @RequestBody SiteBookOrderRequest request) {
        return service.place(requireUser(userId), request);
    }

    @GetMapping("/api/v1/book-orders/{orderId}/details")
    public SiteBookOrderDetailDto details(@CurrentUser Integer userId, @PathVariable Long orderId) {
        return service.detailsForOwner(requireUser(userId), orderId);
    }

    private static Integer requireUser(Integer userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to continue");
        }
        return userId;
    }
}
