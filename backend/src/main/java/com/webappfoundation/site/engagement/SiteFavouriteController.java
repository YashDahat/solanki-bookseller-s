package com.webappfoundation.site.engagement;

import com.webappfoundation.security.CurrentUser;
import com.webappfoundation.site.books.SiteBookDto;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/favourites")
public class SiteFavouriteController {

    private final SiteFavouriteService service;

    public SiteFavouriteController(SiteFavouriteService service) {
        this.service = service;
    }

    @GetMapping
    public List<SiteBookDto> list(@CurrentUser Integer userId) {
        return service.list(requireUser(userId));
    }

    @GetMapping("/ids")
    public List<Long> ids(@CurrentUser Integer userId) {
        return service.ids(requireUser(userId));
    }

    @PostMapping("/{bookId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@CurrentUser Integer userId, @PathVariable Long bookId) {
        service.add(requireUser(userId), bookId);
    }

    @DeleteMapping("/{bookId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@CurrentUser Integer userId, @PathVariable Long bookId) {
        service.remove(requireUser(userId), bookId);
    }

    private static Integer requireUser(Integer userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to continue");
        }
        return userId;
    }
}
