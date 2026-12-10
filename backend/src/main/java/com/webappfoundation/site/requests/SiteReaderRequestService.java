package com.webappfoundation.site.requests;

import com.webappfoundation.dto.BulkUploadResult;
import com.webappfoundation.dto.CartLineInput;
import com.webappfoundation.dto.OrderDto;
import com.webappfoundation.dto.PlaceOrderRequest;
import com.webappfoundation.exception.ResourceNotFoundException;
import com.webappfoundation.model.FulfillmentType;
import com.webappfoundation.model.Order;
import com.webappfoundation.model.PaymentMode;
import com.webappfoundation.model.User;
import com.webappfoundation.model.WorkflowStage;
import com.webappfoundation.repository.OrderRepository;
import com.webappfoundation.repository.UserRepository;
import com.webappfoundation.service.AuditService;
import com.webappfoundation.service.OrderService;
import com.webappfoundation.service.SpreadsheetParser;
import com.webappfoundation.service.WorkflowService;
import com.webappfoundation.site.books.SiteBook;
import com.webappfoundation.site.books.SiteBookDto;
import com.webappfoundation.site.books.SiteBookGenre;
import com.webappfoundation.site.books.SiteBookRepository;
import com.webappfoundation.site.books.SiteBookService;
import com.webappfoundation.site.common.SiteValidation;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * "Ask Anand" reader requests. Each submission places a ₹0 order (itemType REQUEST, workflow reader_request)
 * through the fenced {@link OrderService}, which marks it paid and moves it to RECEIVED at once, and stores the
 * request inputs in the same transaction. The request is then a conversation: Anand replies (with optional
 * picks) and the reader can answer back, as many times as needed, until it is closed or withdrawn. Anand's
 * replies advance the order to ANSWERED; a reader follow-up on an ANSWERED request moves it back to
 * IN_PROGRESS so it shows up again as waiting for Anand. Stage moves always go through OrderService.
 */
@Service
public class SiteReaderRequestService {

    public static final String WORKFLOW = "reader_request";
    public static final String STAGE_IN_PROGRESS = "IN_PROGRESS";
    public static final String STAGE_ANSWERED = "ANSWERED";
    public static final String STAGE_CLOSED = "CLOSED";
    public static final String STAGE_CANCELLED = "CANCELLED";
    private static final int MAX_PICKS = 6;
    private static final int MAX_MESSAGE = 2000;

    private final SiteReaderRequestRepository requestRepository;
    private final SiteRequestPickRepository pickRepository;
    private final SiteRequestItemRepository itemRepository;
    private final SiteRequestMessageRepository messageRepository;
    private final SiteBookRepository bookRepository;
    private final SiteBookService bookService;
    private final OrderService orderService;
    private final OrderRepository orderRepository;
    private final WorkflowService workflowService;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final SpreadsheetParser spreadsheetParser;

    public SiteReaderRequestService(SiteReaderRequestRepository requestRepository,
                                    SiteRequestPickRepository pickRepository,
                                    SiteRequestItemRepository itemRepository,
                                    SiteRequestMessageRepository messageRepository,
                                    SiteBookRepository bookRepository,
                                    SiteBookService bookService,
                                    OrderService orderService,
                                    OrderRepository orderRepository,
                                    WorkflowService workflowService,
                                    UserRepository userRepository,
                                    AuditService auditService,
                                    SpreadsheetParser spreadsheetParser) {
        this.requestRepository = requestRepository;
        this.pickRepository = pickRepository;
        this.itemRepository = itemRepository;
        this.messageRepository = messageRepository;
        this.bookRepository = bookRepository;
        this.bookService = bookService;
        this.orderService = orderService;
        this.orderRepository = orderRepository;
        this.workflowService = workflowService;
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.spreadsheetParser = spreadsheetParser;
    }

    // ── Validation ──

    public Map<String, String> validate(SiteReaderRequestInput in) {
        Map<String, String> e = new LinkedHashMap<>();
        if (in == null) {
            e.put("form", "Request details are required");
            return e;
        }
        if (in.getRequestType() == null) {
            e.put("requestType", "Choose what you'd like Anand to do");
        }
        if (in.getRequestType() == SiteRequestType.RECOMMEND) {
            int len = SiteValidation.length(in.getLastLoved());
            if (len < 2 || len > 200) e.put("lastLoved", "Tell us the last book you loved (2–200 characters)");
            if (SiteValidation.length(in.getFavouriteAuthors()) > 200) e.put("favouriteAuthors", "Favourite authors can be at most 200 characters");
            String genres = SiteValidation.trimToNull(in.getGenres());
            if (genres != null) {
                if (genres.length() > 300) {
                    e.put("genres", "Too many genres selected");
                } else {
                    for (String g : genres.split(",")) {
                        String code = g.trim();
                        if (code.isEmpty()) continue;
                        boolean ok = false;
                        for (SiteBookGenre sg : SiteBookGenre.values()) {
                            if (sg.name().equals(code)) { ok = true; break; }
                        }
                        if (!ok) { e.put("genres", "Unknown genre: " + code); break; }
                    }
                }
            }
        }
        if (in.getRequestType() == SiteRequestType.SOURCE || in.getRequestType() == SiteRequestType.NOTIFY) {
            int len = SiteValidation.length(in.getTitle());
            if (len < 1 || len > 200) e.put("title", "Tell us the book's title (max 200 characters)");
            if (SiteValidation.length(in.getAuthor()) > 120) e.put("author", "Author can be at most 120 characters");
            if (SiteValidation.length(in.getEdition()) > 80) e.put("edition", "Edition can be at most 80 characters");
            if (in.getCopies() != null && (in.getCopies() < 1 || in.getCopies() > 20)) e.put("copies", "Copies must be between 1 and 20");
        }
        String isbn = SiteValidation.trimToNull(in.getIsbn());
        if (isbn != null && !SiteValidation.validIsbn(isbn)) {
            e.put("isbn", "ISBN must be 10 or 13 digits with a valid check digit");
        }
        if (in.getReadingFor() == SiteReadingFor.CHILD) {
            if (in.getChildAge() == null || in.getChildAge() < 1 || in.getChildAge() > 17) {
                e.put("childAge", "Child's age must be between 1 and 17");
            }
        }
        if (SiteValidation.trimToNull(in.getContactPhone()) == null) {
            e.put("contactPhone", "Add a phone number so Anand can reach you");
        } else if (!SiteValidation.validMobile(in.getContactPhone())) {
            e.put("contactPhone", "Enter a 10-digit mobile number starting with 6-9");
        }
        if (SiteValidation.length(in.getNotes()) > 500) e.put("notes", "Notes can be at most 500 characters");
        return e;
    }

    // ── Customer ──

    @Transactional
    public Map<String, Object> submit(Integer userId, SiteReaderRequestInput in) {
        Map<String, String> errors = validate(in);
        if (!errors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join(" · ", errors.values()));
        }
        SiteRequestItem item = itemRepository.findFirstByRequestTypeAndActiveTrue(in.getRequestType())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "This kind of request is paused right now — please call or WhatsApp the stall"));
        OrderDto order = orderService.placeOrder(userId, PlaceOrderRequest.builder()
                .items(List.of(CartLineInput.builder()
                        .itemType(SiteRequestCatalogResolver.ITEM_TYPE).itemId(item.getId()).quantity(1).build()))
                .fulfillmentType(FulfillmentType.SELF_PICKUP)
                .paymentMode(PaymentMode.ONLINE)
                .connectorSelections(Map.of())
                .build());
        boolean recommend = in.getRequestType() == SiteRequestType.RECOMMEND;
        SiteReaderRequest r = SiteReaderRequest.builder()
                .orderId(order.getId())
                .userId(userId)
                .requestType(in.getRequestType())
                .lastLoved(recommend ? SiteValidation.trimToNull(in.getLastLoved()) : null)
                .favouriteAuthors(recommend ? SiteValidation.trimToNull(in.getFavouriteAuthors()) : null)
                .genres(recommend ? normaliseGenres(in.getGenres()) : null)
                .readingFor(in.getReadingFor() == null ? SiteReadingFor.SELF : in.getReadingFor())
                .childAge(in.getReadingFor() == SiteReadingFor.CHILD ? in.getChildAge() : null)
                .budget(in.getBudget())
                .language(in.getLanguage())
                .title(recommend ? null : SiteValidation.trimToNull(in.getTitle()))
                .author(recommend ? null : SiteValidation.trimToNull(in.getAuthor()))
                .isbn(SiteValidation.trimToNull(in.getIsbn()) == null ? null : SiteValidation.normaliseIsbn(in.getIsbn()))
                .edition(recommend ? null : SiteValidation.trimToNull(in.getEdition()))
                .copies(recommend ? null : (in.getCopies() == null ? 1 : in.getCopies()))
                .contactPhone(SiteValidation.normalisePhone(in.getContactPhone()))
                .preferWhatsapp(in.getPreferWhatsapp() == null || in.getPreferWhatsapp())
                .notes(SiteValidation.trimToNull(in.getNotes()))
                .createdAt(Instant.now())
                .build();
        r = requestRepository.save(r);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("order", order);
        out.put("request", toDto(r, orderRepository.findById(order.getId()).orElse(null), true, List.of()));
        return out;
    }

    public List<SiteReaderRequestDto> mine(Integer userId) {
        List<SiteReaderRequest> rows = requestRepository.findByUserIdOrderByCreatedAtDesc(userId);
        Map<Long, Order> orders = ordersFor(rows);
        Map<Long, List<SiteRequestMessage>> messages = messagesFor(rows);
        return rows.stream()
                .map(r -> toDto(r, orders.get(r.getOrderId()), false, messages.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    public SiteReaderRequestDto byOrder(Integer userId, Long orderId) {
        SiteReaderRequest r = requestRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("No request for order " + orderId));
        if (!r.getUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your request");
        }
        return toDto(r, orderRepository.findById(orderId).orElse(null), true,
                messageRepository.findByRequestIdOrderByCreatedAtAsc(r.getId()));
    }

    /** A reader's follow-up on their own request. Re-opens an answered request for Anand. */
    @Transactional
    public SiteReaderRequestDto readerMessage(Integer userId, Long requestId, SiteRequestMessageInput in) {
        SiteReaderRequest r = find(requestId);
        if (!r.getUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your request");
        }
        String body = requireBody(in);
        Order order = orderRepository.findById(r.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + r.getOrderId()));
        String stage = order.getCurrentStageCode();
        if (STAGE_CANCELLED.equals(stage) || STAGE_CLOSED.equals(stage)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This request is closed — start a new one and Anand will pick it up");
        }
        messageRepository.save(SiteRequestMessage.builder()
                .requestId(r.getId()).author(SiteRequestMessageAuthor.READER).body(body).createdAt(Instant.now())
                .build());
        if (STAGE_ANSWERED.equals(stage)) {
            orderService.advanceStage(r.getOrderId(), STAGE_IN_PROGRESS);
        }
        return byOrder(userId, r.getOrderId());
    }

    // ── Admin ──

    public List<SiteReaderRequestDto> adminList(String status, SiteRequestType type) {
        List<SiteReaderRequest> rows = requestRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(r -> type == null || r.getRequestType() == type)
                .toList();
        Map<Long, Order> orders = ordersFor(rows);
        Map<Integer, String> names = namesFor(rows);
        Map<Long, List<SiteRequestMessage>> messages = messagesFor(rows);
        String wanted = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        List<SiteReaderRequestDto> out = new ArrayList<>();
        for (SiteReaderRequest r : rows) {
            Order o = orders.get(r.getOrderId());
            if (wanted != null && (o == null || !wanted.equals(o.getCurrentStageCode()))) continue;
            SiteReaderRequestDto dto = toDto(r, o, true, messages.getOrDefault(r.getId(), List.of()));
            dto.setCustomerName(names.get(r.getUserId()));
            out.add(dto);
        }
        return out;
    }

    public SiteReaderRequestDto adminGet(Long id) {
        SiteReaderRequest r = find(id);
        SiteReaderRequestDto dto = toDto(r, orderRepository.findById(r.getOrderId()).orElse(null), true,
                messageRepository.findByRequestIdOrderByCreatedAtAsc(r.getId()));
        dto.setCustomerName(namesFor(List.of(r)).get(r.getUserId()));
        return dto;
    }

    /** Anand's reply: adds a message to the conversation and refreshes the picks shown to the reader. */
    @Transactional
    public SiteReaderRequestDto reply(Long id, SiteReplyRequest req) {
        SiteReaderRequest r = find(id);
        String text = req == null ? null : SiteValidation.trimToNull(req.getReplyText());
        if (text == null || text.length() > MAX_MESSAGE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reply text is required (max 2000 characters)");
        }
        List<SiteReplyRequest.Pick> picks = req.getPicks() == null ? List.of() : req.getPicks();
        if (picks.size() > MAX_PICKS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At most " + MAX_PICKS + " picks");
        }
        for (SiteReplyRequest.Pick p : picks) {
            if (p.getBookId() == null || !bookService.exists(p.getBookId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown book in picks: " + p.getBookId());
            }
            if (SiteValidation.length(p.getNote()) > 280) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick notes can be at most 280 characters");
            }
        }
        applyReply(r, text, picks);
        auditService.record("SITE_READER_REQUEST_REPLIED", "SUCCESS", "SITE_READER_REQUEST", String.valueOf(r.getId()),
                "order=" + r.getOrderId() + " picks=" + picks.size());
        return adminGet(r.getId());
    }

    /** Bulk replies. Columns: requestId, replyText, pickSlugs (book slugs separated by ';' or '|'). */
    @Transactional
    public BulkUploadResult bulkReply(MultipartFile file) {
        BulkUploadResult result = BulkUploadResult.builder().build();
        List<Map<String, String>> rows = spreadsheetParser.parse(file);
        int rowNum = 1;
        for (Map<String, String> row : rows) {
            rowNum++;
            Integer reqId = SiteValidation.parseInt(row.get("requestid"));
            String text = SiteValidation.trimToNull(row.get("replytext"));
            if (reqId == null || text == null || text.length() > MAX_MESSAGE) {
                result.addError(rowNum, "requestId and replyText (max 2000) are required");
                continue;
            }
            SiteReaderRequest r = requestRepository.findById(reqId.longValue()).orElse(null);
            if (r == null) {
                result.addError(rowNum, "Unknown request " + reqId);
                continue;
            }
            if (r.getRepliedAt() != null) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            List<SiteReplyRequest.Pick> picks = new ArrayList<>();
            String slugs = SiteValidation.trimToNull(row.get("pickslugs"));
            boolean bad = false;
            if (slugs != null) {
                for (String slug : slugs.split("[;|]")) {
                    String s = slug.trim();
                    if (s.isEmpty()) continue;
                    SiteBook b = bookRepository.findBySlug(s).orElse(null);
                    if (b == null) {
                        result.addError(rowNum, "Unknown book slug: " + s);
                        bad = true;
                        break;
                    }
                    picks.add(new SiteReplyRequest.Pick(b.getId(), null));
                }
            }
            if (bad) continue;
            if (picks.size() > MAX_PICKS) {
                result.addError(rowNum, "At most " + MAX_PICKS + " picks");
                continue;
            }
            try {
                applyReply(r, text, picks);
                result.setCreated(result.getCreated() + 1);
            } catch (ResponseStatusException ex) {
                result.addError(rowNum, ex.getReason());
            }
        }
        auditService.record("SITE_READER_REQUEST_BULK_REPLY", "SUCCESS", "SITE_READER_REQUEST", null,
                "replied=" + result.getCreated() + " skipped=" + result.getSkipped() + " failed=" + result.getFailed());
        return result;
    }

    private void applyReply(SiteReaderRequest r, String text, List<SiteReplyRequest.Pick> picks) {
        Order order = orderRepository.findById(r.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + r.getOrderId()));
        String stage = order.getCurrentStageCode();
        if (STAGE_CANCELLED.equals(stage)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request was withdrawn");
        }
        Instant now = Instant.now();
        // Requests answered before conversations existed keep their first reply as the opening Anand message.
        List<SiteRequestMessage> existing = messageRepository.findByRequestIdOrderByCreatedAtAsc(r.getId());
        if (existing.isEmpty() && r.getReplyText() != null && r.getRepliedAt() != null) {
            messageRepository.save(SiteRequestMessage.builder()
                    .requestId(r.getId()).author(SiteRequestMessageAuthor.ANAND)
                    .body(r.getReplyText()).createdAt(r.getRepliedAt())
                    .build());
        }
        messageRepository.save(SiteRequestMessage.builder()
                .requestId(r.getId()).author(SiteRequestMessageAuthor.ANAND).body(text).createdAt(now)
                .build());
        r.setReplyText(text);
        r.setRepliedAt(now);
        requestRepository.save(r);
        pickRepository.deleteAll(pickRepository.findByRequestIdOrderByPositionAsc(r.getId()));
        int pos = 1;
        for (SiteReplyRequest.Pick p : picks) {
            pickRepository.save(SiteRequestPick.builder()
                    .requestId(r.getId()).bookId(p.getBookId()).position(pos++)
                    .note(SiteValidation.trimToNull(p.getNote()))
                    .build());
        }
        if (!STAGE_ANSWERED.equals(stage) && !STAGE_CLOSED.equals(stage)) {
            orderService.advanceStage(r.getOrderId(), STAGE_ANSWERED);
        }
    }

    // ── Helpers ──

    private SiteReaderRequest find(Long id) {
        return requestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Request not found: " + id));
    }

    private static String requireBody(SiteRequestMessageInput in) {
        String body = in == null ? null : SiteValidation.trimToNull(in.getBody());
        if (body == null || body.length() > MAX_MESSAGE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Write a message (max 2000 characters)");
        }
        return body;
    }

    private Map<Long, Order> ordersFor(List<SiteReaderRequest> rows) {
        Set<Long> ids = rows.stream().map(SiteReaderRequest::getOrderId).collect(Collectors.toSet());
        if (ids.isEmpty()) return Map.of();
        return orderRepository.findAllById(ids).stream().collect(Collectors.toMap(Order::getId, Function.identity()));
    }

    private Map<Long, List<SiteRequestMessage>> messagesFor(List<SiteReaderRequest> rows) {
        Set<Long> ids = rows.stream().map(SiteReaderRequest::getId).collect(Collectors.toSet());
        if (ids.isEmpty()) return Map.of();
        return messageRepository.findByRequestIdInOrderByCreatedAtAsc(ids).stream()
                .collect(Collectors.groupingBy(SiteRequestMessage::getRequestId));
    }

    private Map<Integer, String> namesFor(List<SiteReaderRequest> rows) {
        Set<Integer> ids = rows.stream().map(SiteReaderRequest::getUserId).collect(Collectors.toSet());
        Map<Integer, String> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        for (User u : userRepository.findAllById(ids)) {
            String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                    + (u.getLastName() == null ? "" : u.getLastName())).trim();
            out.put(u.getId(), name);
        }
        return out;
    }

    /** The conversation thread; a legacy single reply (no stored messages) is shown as Anand's first message. */
    private static List<SiteRequestMessageDto> thread(SiteReaderRequest r, List<SiteRequestMessage> rows) {
        List<SiteRequestMessageDto> out = new ArrayList<>();
        boolean hasAnand = rows.stream().anyMatch(m -> m.getAuthor() == SiteRequestMessageAuthor.ANAND);
        if (!hasAnand && r.getReplyText() != null && r.getRepliedAt() != null) {
            out.add(SiteRequestMessageDto.builder()
                    .author(SiteRequestMessageAuthor.ANAND).body(r.getReplyText()).createdAt(r.getRepliedAt())
                    .build());
        }
        for (SiteRequestMessage m : rows) {
            out.add(SiteRequestMessageDto.builder()
                    .id(m.getId()).author(m.getAuthor()).body(m.getBody()).createdAt(m.getCreatedAt())
                    .build());
        }
        out.sort(Comparator.comparing(SiteRequestMessageDto::getCreatedAt,
                Comparator.nullsFirst(Comparator.naturalOrder())));
        return out;
    }

    private SiteReaderRequestDto toDto(SiteReaderRequest r, Order o, boolean withPicks, List<SiteRequestMessage> rows) {
        String stageLabel = null;
        boolean cancellable = false;
        if (o != null && o.getCurrentStageCode() != null) {
            for (WorkflowStage s : workflowService.stages(o.getWorkflowCode())) {
                if (s.getCode().equals(o.getCurrentStageCode())) {
                    stageLabel = s.getLabel();
                    cancellable = s.isCancellable();
                    break;
                }
            }
        }
        List<SiteReaderRequestDto.PickDto> picks = null;
        if (withPicks) {
            List<SiteRequestPick> pickRows = pickRepository.findByRequestIdOrderByPositionAsc(r.getId());
            Map<Long, SiteBookDto> books = bookService.byIds(pickRows.stream().map(SiteRequestPick::getBookId).toList());
            picks = new ArrayList<>();
            for (SiteRequestPick p : pickRows) {
                SiteBookDto b = books.get(p.getBookId());
                if (b == null) continue; // book since deleted
                picks.add(SiteReaderRequestDto.PickDto.builder().position(p.getPosition()).note(p.getNote()).book(b).build());
            }
        }
        List<SiteRequestMessageDto> messages = thread(r, rows == null ? List.of() : rows);
        String stage = o == null ? null : o.getCurrentStageCode();
        boolean open = !STAGE_CANCELLED.equals(stage) && !STAGE_CLOSED.equals(stage);
        boolean awaitingAnand = open && (messages.isEmpty()
                ? r.getRepliedAt() == null
                : messages.get(messages.size() - 1).getAuthor() == SiteRequestMessageAuthor.READER);
        Instant lastActivity = messages.isEmpty() ? r.getCreatedAt() : messages.get(messages.size() - 1).getCreatedAt();
        return SiteReaderRequestDto.builder()
                .id(r.getId())
                .orderId(r.getOrderId())
                .orderNumber(o == null ? null : o.getOrderNumber())
                .stageCode(stage)
                .stageLabel(stageLabel)
                .cancellable(cancellable)
                .requestType(r.getRequestType())
                .lastLoved(r.getLastLoved())
                .favouriteAuthors(r.getFavouriteAuthors())
                .genres(r.getGenres())
                .readingFor(r.getReadingFor())
                .childAge(r.getChildAge())
                .budget(r.getBudget())
                .budgetLabel(r.getBudget() == null ? null : r.getBudget().getLabel())
                .language(r.getLanguage())
                .title(r.getTitle())
                .author(r.getAuthor())
                .isbn(r.getIsbn())
                .edition(r.getEdition())
                .copies(r.getCopies())
                .contactPhone(r.getContactPhone())
                .preferWhatsapp(r.isPreferWhatsapp())
                .notes(r.getNotes())
                .replyText(r.getReplyText())
                .repliedAt(r.getRepliedAt())
                .createdAt(r.getCreatedAt())
                .picks(picks)
                .messages(messages)
                .awaitingAnand(awaitingAnand)
                .open(open)
                .lastActivityAt(lastActivity)
                .build();
    }

    private static String normaliseGenres(String raw) {
        String t = SiteValidation.trimToNull(raw);
        if (t == null) return null;
        List<String> parts = new ArrayList<>();
        for (String g : t.split(",")) {
            String c = g.trim();
            if (!c.isEmpty() && !parts.contains(c)) parts.add(c);
        }
        return parts.isEmpty() ? null : String.join(",", parts);
    }
}
