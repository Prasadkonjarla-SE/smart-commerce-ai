package com.smartcommerce.orderservice.incident;

import com.smartcommerce.orderservice.error.ConflictException;
import com.smartcommerce.orderservice.error.NotFoundException;
import com.smartcommerce.orderservice.incident.IncidentEnums.ProposedAction;
import com.smartcommerce.orderservice.incident.IncidentEnums.RequestedAction;
import com.smartcommerce.orderservice.incident.dto.IncidentDtos.DecisionRequest;
import com.smartcommerce.orderservice.incident.dto.IncidentDtos.DecisionResponse;
import com.smartcommerce.orderservice.incident.dto.IncidentDtos.SubmitIncidentRequest;
import com.smartcommerce.orderservice.messaging.EventOutbox;
import com.smartcommerce.orderservice.messaging.Events;
import com.smartcommerce.orderservice.observability.CorrelationIdFilter;
import com.smartcommerce.orderservice.observability.OrderMetrics;
import com.smartcommerce.orderservice.order.OrderEntity;
import com.smartcommerce.orderservice.order.OrderRepository;
import com.smartcommerce.orderservice.order.OrderService;
import com.smartcommerce.orderservice.order.dto.OrderDtos.IncidentView;
import com.smartcommerce.orderservice.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class IncidentService {

    private static final Logger log = LoggerFactory.getLogger(IncidentService.class);
    private static final String NOT_AWAITING = "This incident has no action awaiting approval.";

    private final OrderRepository orders;
    private final IncidentRepository incidents;
    private final ApprovalAuditRepository audits;
    private final EventOutbox outbox;
    private final OrderMetrics metrics;

    public IncidentService(OrderRepository orders, IncidentRepository incidents, ApprovalAuditRepository audits,
                           EventOutbox outbox, OrderMetrics metrics) {
        this.orders = orders;
        this.incidents = incidents;
        this.audits = audits;
        this.outbox = outbox;
        this.metrics = metrics;
    }

    /** A customer reports a problem with their own order. */
    @Transactional
    public IncidentView submit(CurrentUser customer, UUID orderId, SubmitIncidentRequest request) {
        OrderEntity order = orders.findById(orderId)
                .filter(o -> o.getUserId().equals(customer.id()))
                .orElseThrow(OrderService::orderNotFound);

        RequestedAction requested = request.requestedAction();
        if (requested != null && order.getStatus().isClosed()) {
            throw new ConflictException("This order is already cancelled or refunded.");
        }
        if (requested == RequestedAction.CANCELLATION && order.getStatus().isPastCancellation()) {
            throw new ConflictException("This order has shipped and can no longer be cancelled; request a return instead.");
        }

        ProposedAction action = requested == null ? null : requested.toProposedAction();
        Incident incident = new Incident(order, customer.id(), request.category(), request.description().trim(),
                action, CorrelationIdFilter.currentOrNew());
        incidents.save(incident);

        outbox.publishAfterCommit(Events.INCIDENT_TOPIC, incident.getId().toString(),
                Events.IncidentSubmitted.of(incident.getId(), orderId, incident.getCategory().name(),
                        action == null ? null : action.name(), incident.isRequiresHumanApproval(),
                        incident.getDescription()));
        metrics.incidentSubmitted(incident.getCategory().name());
        log.info("Incident {} submitted for order {} (status {})", incident.getId(), orderId, incident.getStatus());
        return OrderService.toIncidentView(incident);
    }

    /**
     * Human-in-the-loop decision by SUPPORT_AGENT or ADMIN (enforced with @PreAuthorize on the
     * controller and approval_audit's actor_role CHECK in the database). The incident update, the
     * append-only audit row and the outgoing event all commit together or not at all.
     */
    @Transactional
    public DecisionResponse decide(CurrentUser actor, UUID incidentId, DecisionRequest request) {
        Incident incident = incidents.findById(incidentId)
                .orElseThrow(() -> new NotFoundException("Incident not found."));
        if (!incident.isAwaitingApproval()) {
            throw new ConflictException(NOT_AWAITING);
        }

        Instant now = Instant.now();
        String role = actor.approvalRole();
        incident.applyDecision(request.decision(), now);
        try {
            incidents.saveAndFlush(incident);
        } catch (ObjectOptimisticLockingFailureException e) {
            // Another agent decided this incident between our read and write.
            throw new ConflictException(NOT_AWAITING);
        }

        UUID orderId = incident.getOrder().getId();
        ApprovalAudit audit = audits.save(new ApprovalAudit(incidentId, orderId, incident.getProposedAction(),
                request.decision(), actor.id(), role, request.reason().trim(), CorrelationIdFilter.currentOrNew(), now));

        outbox.publishAfterCommit(Events.INCIDENT_TOPIC, incidentId.toString(),
                Events.IncidentDecision.of(incidentId, orderId, audit.getId(), audit.getAction().name(),
                        audit.getDecision().name(), actor.id(), role));
        metrics.incidentDecision(request.decision().name(), role);
        log.info("Incident {} {} by {} {}", incidentId, request.decision(), role, actor.id());

        return new DecisionResponse(incidentId, orderId, incident.getStatus(), audit.getAction(), audit.getDecision(),
                audit.getId(), actor.id(), role, audit.getReason(), audit.getDecidedAt());
    }
}
