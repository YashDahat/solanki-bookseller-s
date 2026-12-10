package com.webappfoundation.site.requests;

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
import java.util.List;
import java.util.Map;

/** Customer side of Ask Anand: public draft validation, signed-in submit, reads and follow-up messages. */
@RestController
public class SiteReaderRequestController {

    private final SiteReaderRequestService service;

    public SiteReaderRequestController(SiteReaderRequestService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/public/reader-requests/draft-validate")
    public Map<String, Object> draftValidate(@RequestBody SiteReaderRequestInput input) {
        Map<String, String> errors = service.validate(input);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("valid", errors.isEmpty());
        out.put("errors", errors);
        return out;
    }

    @PostMapping("/api/v1/reader-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> submit(@CurrentUser Integer userId, @RequestBody SiteReaderRequestInput input) {
        return service.submit(requireUser(userId), input);
    }

    @GetMapping("/api/v1/reader-requests/mine")
    public List<SiteReaderRequestDto> mine(@CurrentUser Integer userId) {
        return service.mine(requireUser(userId));
    }

    @GetMapping("/api/v1/reader-requests/by-order/{orderId}")
    public SiteReaderRequestDto byOrder(@CurrentUser Integer userId, @PathVariable Long orderId) {
        return service.byOrder(requireUser(userId), orderId);
    }

    @PostMapping("/api/v1/reader-requests/{id}/messages")
    public SiteReaderRequestDto message(@CurrentUser Integer userId, @PathVariable Long id,
                                        @RequestBody SiteRequestMessageInput input) {
        return service.readerMessage(requireUser(userId), id, input);
    }

    private static Integer requireUser(Integer userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to continue");
        }
        return userId;
    }
}
