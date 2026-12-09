package com.webappfoundation.site.engagement;

import com.webappfoundation.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/** Customer suggestions (signed-in) + the public "ideas we acted on" list. */
@RestController
public class SiteSuggestionController {

    private final SiteSuggestionService service;

    public SiteSuggestionController(SiteSuggestionService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/suggestions")
    @ResponseStatus(HttpStatus.CREATED)
    public SiteSuggestion submit(@CurrentUser Integer userId, @RequestBody SiteSuggestionInput input) {
        return service.submit(requireUser(userId), input);
    }

    @GetMapping("/api/v1/suggestions/mine")
    public List<SiteSuggestion> mine(@CurrentUser Integer userId) {
        return service.mine(requireUser(userId));
    }

    @GetMapping("/api/v1/public/suggestions/acted-on")
    public List<Map<String, Object>> actedOn() {
        return service.actedOn();
    }

    private static Integer requireUser(Integer userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to continue");
        }
        return userId;
    }
}
