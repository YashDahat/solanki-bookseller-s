package com.webappfoundation.site.purchasing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Reads a distributor bill (photo or PDF) with the Gemini vision API and returns structured JSON:
 * image -> Gemini (JSON-schema constrained output) -> {@link SiteExtractedInvoice}. Calibrated for the
 * India Book Distributors (IBD) Pune tax-invoice layout and the shorter Appa Balwant Chowk memo layout, and tolerant
 * of other GST / computer bills.
 * Reads the distributor and publisher headers alongside each line's ISBN, title, publisher and net rate so the
 * ISBN's publisher/distributor directory can be appended on commit.
 *
 * The key comes from the GEMINI_API_KEY environment variable (see .env.example); it is sent only in the
 * x-goog-api-key header and never logged, audited or returned. Without a key the endpoint answers 503.
 * Uses its own private JSON mapper: Spring Boot 4 registers a Jackson 3 mapper, not a Jackson 2 ObjectMapper bean.
 */
@Service
public class SiteGeminiInvoiceExtractor {

    private static final Logger log = LoggerFactory.getLogger(SiteGeminiInvoiceExtractor.class);
    private static final String ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent";

    static final String PROMPT = """
            You are reading a purchase bill (tax invoice) from a book distributor or publisher to Solanki Booksellers, Pune.
            Most bills come from India Book Distributors (Bombay) Ltd, Pune branch (IBD Pune); others come from local
            distributors in Camp or at Appa Balwant Chowk, or straight from a publisher. A computer bill has a header with
            the seller's name, the invoice number ("Invoice No" / "Bill No") and date, then a table whose columns are usually:
            Sr No | ISBN | Title | Author | Publisher | Qty | Price or MRP (INR, sometimes a foreign price plus a
            conversion rate) | Disc % | Rate / Net Rate | Net Amount / Net Value.
            Local distributors at Appa Balwant Chowk often print a shorter cash/credit memo (sometimes partly
            handwritten): the seller name and "Memo No" / "Bill No" at the top, then Particulars (title, sometimes with
            the author after a dash) | Qty | Rate or MRP | Less % or Disc | Amount, often with no ISBN or publisher column.
            Read those the same way: Particulars is the title, Rate/MRP is unitMrp, Less %/Disc is discountPercent and
            Amount is netValue.
            Extract the bill into JSON:
            - invoiceNo: the bill/invoice number exactly as printed.
            - invoiceDate: the bill date as YYYY-MM-DD (Indian bills print DD/MM/YYYY or DD-MM-YY).
            - distributorName: the seller (supplier / distributor) name from the bill header, without the address or GSTIN.
            - publisherName: the publisher named in the header ONLY when the whole bill is from or for one publisher
              (for example a publisher's own invoice, or "Publisher: Penguin" printed once above the table); otherwise null.
            - lines[]: isbn13 (digits only, ISBN-13 or ISBN-10 exactly as printed, without hyphens or spaces), title, author,
              publisher (from the row's Publisher column; if the row has none, repeat the header publisher, else null),
              hsnCode (often 4901), quantity (whole number of copies), unitMrp (the INR MRP per copy; if only a
              foreign price and a conversion rate are printed, multiply them), discountPercent (the trade discount, 0-100),
              unitNetRate (the INR net rate per copy if a Rate / Net Rate column is printed, else null),
              netValue (the INR net amount for the row as printed).
            Rules: merge a title that wraps onto a second printed line into one row. Skip sub-totals, grand totals,
            GST/tax summaries, freight, round-off and blank rows. Use null for anything you cannot read; never invent
            ISBNs or publishers. If netValue is not printed, leave it null. Numbers must be plain numbers without currency
            symbols or thousands separators.
            """;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String apiKey;
    private final String model;
    private final HttpClient http;

    public SiteGeminiInvoiceExtractor(@Value("${site.gemini.api-key:}") String apiKey,
                                      @Value("${site.gemini.model:gemini-2.5-flash}") String model) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null || model.isBlank() ? "gemini-2.5-flash" : model.trim();
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public boolean configured() {
        return !apiKey.isEmpty();
    }

    public String model() {
        return model;
    }

    public SiteExtractedInvoice extract(byte[] bytes, String mimeType) {
        if (!configured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Bill reading is not switched on yet. Add GEMINI_API_KEY to the server's .env and restart.");
        }
        String body;
        try {
            body = objectMapper.writeValueAsString(requestBody(bytes, mimeType));
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not prepare the bill for reading");
        }
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(String.format(ENDPOINT, URLEncoder.encode(model, StandardCharsets.UTF_8))))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> res;
        try {
            res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable("Reading the bill was interrupted. Try again.");
        } catch (Exception e) {
            log.warn("[gemini] request failed: {}", e.getClass().getSimpleName());
            throw unavailable("Could not reach Gemini to read the bill. Check the internet connection and try again.");
        }
        if (res.statusCode() == 400 || res.statusCode() == 401 || res.statusCode() == 403) {
            log.warn("[gemini] rejected with HTTP {}", res.statusCode());
            throw unavailable("Gemini refused the request (HTTP " + res.statusCode()
                    + "). Check that GEMINI_API_KEY is valid and the file is a clear photo or PDF.");
        }
        if (res.statusCode() == 429) throw unavailable("Gemini's usage limit was reached. Wait a minute and try again.");
        if (res.statusCode() / 100 != 2) {
            log.warn("[gemini] HTTP {}", res.statusCode());
            throw unavailable("Gemini could not read the bill right now (HTTP " + res.statusCode() + "). Try again.");
        }
        return parse(res.body());
    }

    // ── Helpers ──

    private ObjectNode requestBody(byte[] bytes, String mimeType) {
        ObjectNode root = objectMapper.createObjectNode();
        ObjectNode content = root.putArray("contents").addObject();
        content.put("role", "user");
        ArrayNode parts = content.putArray("parts");
        parts.addObject().put("text", PROMPT);
        ObjectNode inline = parts.addObject().putObject("inline_data");
        inline.put("mime_type", mimeType);
        inline.put("data", Base64.getEncoder().encodeToString(bytes));
        ObjectNode gen = root.putObject("generationConfig");
        gen.put("temperature", 0);
        gen.put("responseMimeType", "application/json");
        gen.set("responseSchema", schema());
        return root;
    }

    private ObjectNode schema() {
        ObjectNode s = objectMapper.createObjectNode();
        s.put("type", "OBJECT");
        ObjectNode props = s.putObject("properties");
        field(props, "invoiceNo", "STRING");
        field(props, "invoiceDate", "STRING");
        field(props, "distributorName", "STRING");
        field(props, "publisherName", "STRING");
        ObjectNode lines = props.putObject("lines");
        lines.put("type", "ARRAY");
        ObjectNode item = lines.putObject("items");
        item.put("type", "OBJECT");
        ObjectNode ip = item.putObject("properties");
        field(ip, "isbn13", "STRING");
        field(ip, "title", "STRING");
        field(ip, "author", "STRING");
        field(ip, "publisher", "STRING");
        field(ip, "hsnCode", "STRING");
        field(ip, "quantity", "INTEGER");
        field(ip, "unitMrp", "NUMBER");
        field(ip, "discountPercent", "NUMBER");
        field(ip, "unitNetRate", "NUMBER");
        field(ip, "netValue", "NUMBER");
        item.putArray("required").add("title").add("quantity");
        s.putArray("required").add("lines");
        return s;
    }

    private static void field(ObjectNode props, String name, String type) {
        ObjectNode f = props.putObject(name);
        f.put("type", type);
        f.put("nullable", true);
    }

    SiteExtractedInvoice parse(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode cand = root.path("candidates").path(0);
            StringBuilder text = new StringBuilder();
            for (JsonNode p : cand.path("content").path("parts")) {
                if (p.hasNonNull("text")) text.append(p.get("text").asText());
            }
            if (text.isEmpty()) {
                String reason = cand.path("finishReason").asText(root.path("promptFeedback").path("blockReason").asText(""));
                throw unavailable("Gemini returned no reading for this bill" + (reason.isEmpty() ? "" : " (" + reason + ")")
                        + ". Try a sharper, well-lit photo.");
            }
            JsonNode j = objectMapper.readTree(stripFences(text.toString()));
            String headerPublisher = str(j, "publisherName");
            List<SiteExtractedInvoiceLine> lines = new ArrayList<>();
            for (JsonNode l : j.path("lines")) {
                String publisher = str(l, "publisher");
                lines.add(SiteExtractedInvoiceLine.builder()
                        .isbn13(str(l, "isbn13"))
                        .title(str(l, "title"))
                        .author(str(l, "author"))
                        .publisher(publisher != null ? publisher : headerPublisher)
                        .hsnCode(str(l, "hsnCode"))
                        .quantity(l.hasNonNull("quantity") && l.get("quantity").isNumber() ? l.get("quantity").asInt() : null)
                        .unitMrp(num(l, "unitMrp"))
                        .discountPercent(num(l, "discountPercent"))
                        .unitNetRate(num(l, "unitNetRate"))
                        .netValue(num(l, "netValue"))
                        .build());
            }
            return SiteExtractedInvoice.builder()
                    .invoiceNo(str(j, "invoiceNo"))
                    .invoiceDate(str(j, "invoiceDate"))
                    .distributorName(str(j, "distributorName"))
                    .publisherName(headerPublisher)
                    .lines(lines)
                    .build();
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[gemini] unreadable response: {}", e.getClass().getSimpleName());
            throw unavailable("Gemini's answer could not be understood. Try again, or type the lines in.");
        }
    }

    private static String stripFences(String s) {
        String t = s.trim();
        if (t.startsWith("```")) {
            int nl = t.indexOf('\n');
            t = nl < 0 ? t : t.substring(nl + 1);
            if (t.endsWith("```")) t = t.substring(0, t.length() - 3);
        }
        return t.trim();
    }

    private static String str(JsonNode n, String f) {
        if (!n.hasNonNull(f)) return null;
        String v = n.get(f).asText().trim();
        return v.isEmpty() || "null".equalsIgnoreCase(v) ? null : v;
    }

    private static BigDecimal num(JsonNode n, String f) {
        if (!n.hasNonNull(f)) return null;
        JsonNode v = n.get(f);
        if (v.isNumber()) return v.decimalValue();
        String s = v.asText().replaceAll("[^0-9.\\-]", "");
        if (s.isEmpty()) return null;
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static ResponseStatusException unavailable(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, msg);
    }
}

