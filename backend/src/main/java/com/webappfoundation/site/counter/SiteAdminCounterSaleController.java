package com.webappfoundation.site.counter;

import com.webappfoundation.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Walk-in counter sales (ADMIN via /api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/counter-sales")
public class SiteAdminCounterSaleController {

    private final SiteCounterSaleService service;

    public SiteAdminCounterSaleController(SiteCounterSaleService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SiteCounterSaleDto create(@CurrentUser Integer userId, @RequestBody SiteCounterSaleRequest request) {
        return service.create(userId, request);
    }

    /** Opens a Razorpay order for the cart (amount priced server-side); the sale is recorded after checkout. */
    @PostMapping("/razorpay-order")
    public SiteCounterRazorpayOrderDto razorpayOrder(@RequestBody SiteCounterSaleRequest request) {
        return service.openRazorpayOrder(request);
    }

    @PostMapping("/{id}/void")
    public SiteCounterSaleDto voidSale(@PathVariable Long id, @RequestBody SiteCounterVoidRequest request) {
        return service.voidSale(id, request);
    }

    @GetMapping
    public List<SiteCounterSaleDto> list(@RequestParam(required = false) String date) {
        return service.list(date);
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(@RequestParam(required = false) String date) {
        return service.summary(date);
    }
}
