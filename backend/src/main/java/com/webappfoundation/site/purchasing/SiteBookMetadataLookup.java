package com.webappfoundation.site.purchasing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Server-side cover art + metadata for new arrivals: Google Books first, Open Library as the fallback.
 * Both are public, key-less APIs; only the ISBN is sent. Never throws: a miss or network error is empty.
 * Uses its own private JSON reader: Spring Boot 4 registers a Jackson 3 mapper, not a Jackson 2 ObjectMapper bean.
 */
@Component
public class SiteBookMetadataLookup {

    private static final Logger log = LoggerFactory.getLogger(SiteBookMetadataLookup.class);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient http;

    public SiteBookMetadataLookup() {
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    public Optional<SiteBookMeta> find(String isbn13) {
        if (isbn13 == null || !isbn13.matches("^\\d{13}$")) return Optional.empty();
        SiteBookMeta g = google(isbn13);
        if (g != null && g.title() != null && g.coverUrl() != null) return Optional.of(g);
        SiteBookMeta o = openLibrary(isbn13);
        if (g == null) return Optional.ofNullable(o);
        if (o == null) return Optional.of(g);
        return Optional.of(new SiteBookMeta(
                g.title() != null ? g.title() : o.title(),
                g.author() != null ? g.author() : o.author(),
                g.publisher() != null ? g.publisher() : o.publisher(),
                g.coverUrl() != null ? g.coverUrl() : o.coverUrl()));
    }

    private SiteBookMeta google(String isbn) {
        JsonNode j = get("https://www.googleapis.com/books/v1/volumes?q=isbn:" + isbn);
        if (j == null) return null;
        JsonNode v = j.path("items").path(0).path("volumeInfo");
        String title = text(v, "title");
        if (title == null) return null;
        List<String> authors = new ArrayList<>();
        v.path("authors").forEach(a -> authors.add(a.asText()));
        JsonNode links = v.path("imageLinks");
        String cover = text(links, "thumbnail");
        if (cover == null) cover = text(links, "smallThumbnail");
        return new SiteBookMeta(clip(title, 200), authors.isEmpty() ? null : clip(String.join(", ", authors), 120),
                clip(text(v, "publisher"), 120), https(cover));
    }

    private SiteBookMeta openLibrary(String isbn) {
        JsonNode j = get("https://openlibrary.org/api/books?bibkeys=ISBN:" + isbn + "&format=json&jscmd=data");
        if (j == null) return null;
        JsonNode v = j.path("ISBN:" + isbn);
        String title = text(v, "title");
        if (title == null) return null;
        List<String> authors = new ArrayList<>();
        v.path("authors").forEach(a -> { if (a.hasNonNull("name")) authors.add(a.get("name").asText()); });
        String publisher = text(v.path("publishers").path(0), "name");
        String cover = text(v.path("cover"), "medium");
        return new SiteBookMeta(clip(title, 200), authors.isEmpty() ? null : clip(String.join(", ", authors), 120),
                clip(publisher, 120), https(cover));
    }

    private JsonNode get(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(6))
                    .header("Accept", "application/json").GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() / 100 != 2) return null;
            return objectMapper.readTree(res.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.debug("[book-lookup] {} failed: {}", url.startsWith("https://www.google") ? "google" : "openlibrary",
                    e.getClass().getSimpleName());
            return null;
        }
    }

    private static String text(JsonNode n, String f) {
        if (n == null || !n.hasNonNull(f)) return null;
        String s = n.get(f).asText().trim();
        return s.isEmpty() ? null : s;
    }

    private static String https(String u) {
        if (u == null) return null;
        String s = u.startsWith("http://") ? "https://" + u.substring(7) : u;
        return s.length() > 500 ? null : s;
    }

    private static String clip(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
