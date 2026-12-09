package com.webappfoundation.site.books;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Public book browsing (no auth). */
@RestController
@RequestMapping("/api/v1/public/books")
public class SitePublicBookController {

    private final SiteBookService service;

    public SitePublicBookController(SiteBookService service) {
        this.service = service;
    }

    @GetMapping
    public SitePage<SiteBookDto> list(@RequestParam(required = false) String q,
                                      @RequestParam(required = false) String genre,
                                      @RequestParam(required = false) String status,
                                      @RequestParam(required = false) Boolean featured,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "24") int size) {
        SiteBookGenre g = parseOrNull(SiteBookGenre.class, genre);
        SiteShelfStatus s = parseOrNull(SiteShelfStatus.class, status);
        return service.search(q, g, s, featured, page, size);
    }

    @GetMapping("/genres")
    public List<Map<String, Object>> genres() {
        return service.genres();
    }

    @GetMapping("/{slug}")
    public SiteBookDto bySlug(@PathVariable String slug) {
        return service.getBySlug(slug);
    }

    private static <E extends Enum<E>> E parseOrNull(Class<E> type, String raw) {
        try {
            return SiteBookService.parseEnum(type, raw, type.getSimpleName());
        } catch (IllegalArgumentException e) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
