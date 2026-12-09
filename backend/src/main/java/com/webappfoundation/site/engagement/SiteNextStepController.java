package com.webappfoundation.site.engagement;

import com.webappfoundation.model.Order;
import com.webappfoundation.model.WorkflowStage;
import com.webappfoundation.repository.OrderRepository;
import com.webappfoundation.security.CurrentUser;
import com.webappfoundation.service.WorkflowService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The signed-in reader's one useful next step: their latest in-progress book order or Ask Anand request,
 * else their last completed book order (for one-tap reorder), else NONE.
 */
@RestController
public class SiteNextStepController {

    private final OrderRepository orderRepository;
    private final WorkflowService workflowService;

    public SiteNextStepController(OrderRepository orderRepository, WorkflowService workflowService) {
        this.orderRepository = orderRepository;
        this.workflowService = workflowService;
    }

    @GetMapping("/api/v1/me/next-step")
    public Map<String, Object> nextStep(@CurrentUser Integer userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to continue");
        }
        List<Order> orders = orderRepository.findByUserIdOrderByCreatedAtDesc(userId);
        Order lastCompletedBook = null;
        for (Order o : orders) {
            WorkflowStage stage = stageOf(o);
            if (stage == null) continue;
            boolean book = "book_order".equals(o.getWorkflowCode());
            boolean request = "reader_request".equals(o.getWorkflowCode());
            if (!book && !request) continue;
            if (!stage.isTerminal()) {
                return result(book ? "BOOK_ORDER" : "READER_REQUEST", o, stage);
            }
            if (book && lastCompletedBook == null && !"CANCELLED".equals(stage.getCode())) {
                lastCompletedBook = o;
            }
        }
        if (lastCompletedBook != null) {
            return result("REORDER", lastCompletedBook, stageOf(lastCompletedBook));
        }
        Map<String, Object> none = new LinkedHashMap<>();
        none.put("kind", "NONE");
        return none;
    }

    private WorkflowStage stageOf(Order o) {
        if (o.getCurrentStageCode() == null || o.getWorkflowCode() == null) return null;
        for (WorkflowStage s : workflowService.stages(o.getWorkflowCode())) {
            if (s.getCode().equals(o.getCurrentStageCode())) return s;
        }
        return null;
    }

    private static Map<String, Object> result(String kind, Order o, WorkflowStage stage) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind);
        m.put("orderId", o.getId());
        m.put("orderNumber", o.getOrderNumber());
        m.put("workflowCode", o.getWorkflowCode());
        m.put("stageCode", stage == null ? null : stage.getCode());
        m.put("stageLabel", stage == null ? null : stage.getLabel());
        m.put("targetMinutes", stage == null ? null : stage.getTargetMinutes());
        m.put("paymentState", o.getPaymentState() == null ? null : o.getPaymentState().name());
        m.put("stageEnteredAt", o.getStageEnteredAt());
        return m;
    }
}
