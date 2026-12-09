package com.webappfoundation.site.requests;

import com.webappfoundation.connector.builtin.EmailConnector;
import com.webappfoundation.dto.WorkflowDto;
import com.webappfoundation.model.RefundPolicy;
import com.webappfoundation.service.WorkflowService;
import com.webappfoundation.site.common.SiteEmailConnector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Defines {@code reader_request} (Ask Anand) and seeds its three ₹0 request items. Uses the SUBMITTED →
 * RECEIVED(onPaidEntry) fallback: the engine treats an automatic move to the stage an order is already in as a
 * no-op, so an initial+onPaidEntry stage would never fire its RECEIVED email.
 */
@Component
@Order(11)
public class SiteReaderRequestWorkflowSeeder {

    private static final Logger log = LoggerFactory.getLogger(SiteReaderRequestWorkflowSeeder.class);

    private final WorkflowService workflowService;
    private final SiteRequestItemRepository itemRepository;

    public SiteReaderRequestWorkflowSeeder(WorkflowService workflowService, SiteRequestItemRepository itemRepository) {
        this.workflowService = workflowService;
        this.itemRepository = itemRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(11)
    public void seed() {
        try {
            defineWorkflow();
        } catch (Exception e) {
            log.error("reader_request workflow seeding failed: {}", e.getMessage());
        }
        try {
            seedItems();
        } catch (Exception e) {
            log.error("Request item seeding failed: {}", e.getMessage());
        }
    }

    private void defineWorkflow() {
        workflowService.defineWorkflow(WorkflowDto.builder()
                .code(SiteReaderRequestService.WORKFLOW)
                .label("Ask Anand: recommendations and book sourcing")
                .staffRole("Bookseller")
                .isDefault(false)
                .stages(List.of(
                        stage("SUBMITTED", "Sent", true, false, false, true, RefundPolicy.FULL, 100, 10, List.of()),
                        stage("RECEIVED", "Request received", false, true, false, true, RefundPolicy.FULL, 100, 60, List.of(
                                email("request.received"),
                                binding(EmailConnector.ID, EmailConnector.EMAIL_STORE, Map.of()))),
                        stage("IN_PROGRESS", "Anand is on it", false, false, false, true, RefundPolicy.FULL, 100, 1440, List.of()),
                        stage("ANSWERED", "Anand has replied", false, false, false, false, RefundPolicy.NONE, 0, 1440, List.of(
                                email("request.answered"))),
                        stage("CLOSED", "Closed", false, false, true, false, RefundPolicy.NONE, 0, null, List.of(
                                email("request.closed"))),
                        stage("CANCELLED", "Withdrawn", false, false, true, false, RefundPolicy.NONE, 0, null, List.of(
                                email("request.cancelled")))))
                .build());
    }

    private void seedItems() {
        seedItem("ask-anand-recommend", "Recommend my next read",
                "Tell Anand what you loved last and get a hand-picked shortlist.", SiteRequestType.RECOMMEND);
        seedItem("ask-anand-source", "Find this book for me",
                "Not on the shelf? Anand will try to source it for you.", SiteRequestType.SOURCE);
        seedItem("ask-anand-notify", "Tell me when it's in",
                "Get a message as soon as the book you want reaches the stall.", SiteRequestType.NOTIFY);
    }

    private void seedItem(String slug, String name, String description, SiteRequestType type) {
        if (itemRepository.existsBySlug(slug)) return;
        itemRepository.save(SiteRequestItem.builder()
                .slug(slug).name(name).description(description).requestType(type)
                .active(true).workflowCode(SiteReaderRequestService.WORKFLOW)
                .build());
        log.info("Seeded request item {}", slug);
    }

    private static WorkflowDto.StageDto stage(String code, String label, boolean initial, boolean onPaidEntry,
                                              boolean terminal, boolean cancellable, RefundPolicy policy,
                                              Integer refundPercent, Integer targetMinutes,
                                              List<WorkflowDto.BindingDto> bindings) {
        return WorkflowDto.StageDto.builder()
                .code(code).label(label)
                .initial(initial).onPaidEntry(onPaidEntry).terminal(terminal)
                .cancellable(cancellable).refundPolicy(policy).refundPercent(refundPercent)
                .targetMinutes(targetMinutes)
                .bindings(bindings)
                .build();
    }

    private static WorkflowDto.BindingDto binding(String connectorId, String actionCode, Map<String, String> params) {
        return WorkflowDto.BindingDto.builder()
                .connectorId(connectorId).actionCode(actionCode).enabled(true).params(params)
                .build();
    }

    private static WorkflowDto.BindingDto email(String template) {
        return binding(SiteEmailConnector.ID, SiteEmailConnector.NOTIFY_CUSTOMER, Map.of("template", template));
    }
}
