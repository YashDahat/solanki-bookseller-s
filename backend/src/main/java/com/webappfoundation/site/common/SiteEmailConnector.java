package com.webappfoundation.site.common;

import com.webappfoundation.connector.ActionConnector;
import com.webappfoundation.connector.ConnectorAction;
import com.webappfoundation.connector.ConnectorCategory;
import com.webappfoundation.connector.ConnectorResult;
import com.webappfoundation.connector.OrderStageContext;
import com.webappfoundation.model.PaymentState;
import com.webappfoundation.model.User;
import com.webappfoundation.repository.OrderRepository;
import com.webappfoundation.repository.UserRepository;
import com.webappfoundation.service.ConnectorConfigService;
import com.webappfoundation.service.EmailService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

/**
 * Friendly, stage-specific customer emails in the stall's own voice. Each binding carries a short
 * {@code template} param (binding params are limited to 255 chars, so the copy lives here). Uses the
 * foundation {@link EmailService}; never logs PII.
 */
@Component
public class SiteEmailConnector implements ActionConnector {

    public static final String ID = "site.email";
    public static final String NOTIFY_CUSTOMER = "site.email.customer";

    /** subject, heading, message, linkLabel, showRefund */
    private static final Map<String, String[]> TEMPLATES = Map.ofEntries(
            Map.entry("book.paid", new String[]{"Order confirmed", "Thank you — your order is confirmed",
                    "We've received your payment. We'll pull your books off the shelf (or start sourcing them) and let you know as soon as they're set aside.",
                    "See your order", "false"}),
            Map.entry("book.confirmed", new String[]{"Your books are set aside", "Your books are set aside",
                    "Your books are wrapped and waiting at the stall on Moledina Road. We'll tell you the moment they're ready to collect or out for delivery.",
                    "See your order", "false"}),
            Map.entry("book.ready", new String[]{"Ready for pickup / out for delivery", "Your books are ready",
                    "Picking up? Come by 4 Atul Chambers, opposite SGS Mall, Camp (Tue–Sun, closed Mondays). Chose delivery? Your books are on their way within Pune.",
                    "See your order", "false"}),
            Map.entry("book.completed", new String[]{"Thank you for reading with us", "Happy reading!",
                    "Your order is complete. If you have a minute, rate the books you bought and tell us how it went — reviews and feedback earn coins (for writing them, never for the stars you give).",
                    "Rate your books", "false"}),
            Map.entry("book.cancelled", new String[]{"Your order was cancelled", "Your order has been cancelled",
                    "Your book order has been cancelled. If this wasn't what you wanted, message us on WhatsApp (+91 94225 15882) and we'll sort it out.",
                    "See your order", "true"}),
            Map.entry("request.received", new String[]{"We've got your request", "We've got your request",
                    "Thanks for writing in. Anand reads every request himself and will reply here (and on WhatsApp if you asked) — usually by the next morning.",
                    "See your request", "false"}),
            Map.entry("request.answered", new String[]{"Anand has replied", "Anand has replied to your request",
                    "Your reply is ready, with any books Anand picked for you. Open it to read the note and add the books to your bag.",
                    "Read the reply", "false"}),
            Map.entry("request.closed", new String[]{"How did we do?", "How did we do?",
                    "We hope the reply helped you find your next read. Tell us how it went — your feedback earns coins and helps us get better.",
                    "Leave feedback", "false"}),
            Map.entry("request.cancelled", new String[]{"Request withdrawn", "Your request was withdrawn",
                    "Your request has been withdrawn. Whenever you're ready, ask again — or drop by the stall on Moledina Road.",
                    "See your request", "false"}));

    private final EmailService emailService;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final ConnectorConfigService configService;

    @Value("${app.base-url:http://localhost:8080}")
    private String baseUrl;

    public SiteEmailConnector(EmailService emailService, UserRepository userRepository,
                              OrderRepository orderRepository, ConnectorConfigService configService) {
        this.emailService = emailService;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.configService = configService;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Solanki Booksellers emails";
    }

    @Override
    public ConnectorCategory category() {
        return ConnectorCategory.NOTIFICATION;
    }

    @Override
    public boolean enabled() {
        return configService.isEnabled(ID, true);
    }

    @Override
    public Set<ConnectorAction> actions() {
        return Set.of(new ConnectorAction(NOTIFY_CUSTOMER, "Email customer (friendly stage message; param template)"));
    }

    @Override
    public ConnectorResult execute(String actionCode, OrderStageContext ctx) {
        if (!NOTIFY_CUSTOMER.equals(actionCode)) {
            return ConnectorResult.fail("Unknown action " + actionCode);
        }
        String to = ctx.getUserId() == null ? null
                : userRepository.findById(ctx.getUserId()).map(User::getEmail).orElse(null);
        if (to == null || to.isBlank()) {
            return ConnectorResult.fail("No recipient address");
        }
        Map<String, String> p = ctx.getParams() == null ? Map.of() : ctx.getParams();
        String[] t = TEMPLATES.get(p.getOrDefault("template", ""));
        if (t == null) {
            t = new String[]{"An update from Solanki Booksellers", "Order update",
                    "Your order has moved to the next step: " + ctx.getStageCode() + ".", "See your order", "false"};
        }
        String orderNumber = p.get("orderNumber");
        String subject = t[0] + (orderNumber == null ? "" : " — " + orderNumber);
        boolean sent = emailService.sendHtml(to, subject, body(ctx, p, t, orderNumber));
        return sent ? ConnectorResult.ok("Emailed customer (" + ctx.getStageCode() + ")")
                : ConnectorResult.fail("Email send failed");
    }

    private String body(OrderStageContext ctx, Map<String, String> p, String[] t, String orderNumber) {
        String link = baseUrl + "/orders/" + ctx.getOrderId();
        StringBuilder sb = new StringBuilder();
        sb.append("<div style='font-family:Georgia,serif;max-width:560px;margin:auto;color:#1f1b16'>");
        sb.append("<p style='letter-spacing:.08em;text-transform:uppercase;font-size:12px;color:#8a6d3b'>Solanki Booksellers · Camp, Pune</p>");
        sb.append("<h2 style='margin:8px 0 12px'>").append(esc(t[1])).append("</h2>");
        sb.append("<p style='font-size:16px;line-height:1.5'>").append(esc(t[2])).append("</p>");
        if (orderNumber != null) {
            sb.append("<p style='font-size:14px;color:#555'>Reference: <strong>").append(esc(orderNumber)).append("</strong></p>");
        }
        if ("true".equals(t[4])) {
            sb.append("<p style='font-size:14px'>").append(refundLine(ctx.getOrderId(), p.get("refundAmount"))).append("</p>");
        }
        sb.append("<p><a href='").append(link).append("' style='background:#1f3a5f;color:#fff;padding:10px 18px;border-radius:6px;text-decoration:none'>")
                .append(esc(t[3])).append("</a></p>");
        sb.append("<hr style='border:none;border-top:1px solid #eee'>");
        sb.append("<p style='color:#777;font-size:12px'>4 Atul Chambers, Moledina Road, Camp, Pune 411001 · +91 94225 15882 (call or WhatsApp) · Open Tue–Sun, closed Mondays.</p>");
        sb.append("</div>");
        return sb.toString();
    }

    /** A refund is only real when the order was paid (spine sets REFUND_PENDING/REFUNDED on a paid cancel). */
    private String refundLine(Long orderId, String refund) {
        boolean paidRefund = orderId != null && orderRepository.findById(orderId)
                .map(o -> o.getPaymentState() == PaymentState.REFUND_PENDING || o.getPaymentState() == PaymentState.REFUNDED)
                .orElse(false);
        boolean due = false;
        try {
            due = paidRefund && refund != null && !refund.isBlank() && new BigDecimal(refund).signum() > 0;
        } catch (NumberFormatException ignored) {
            // treat as no refund
        }
        return due ? "A refund of ₹" + esc(refund) + " has been started. It usually reaches your account in 5–7 working days."
                : "No payment was taken for this order, so there is nothing to refund.";
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;");
    }
}
