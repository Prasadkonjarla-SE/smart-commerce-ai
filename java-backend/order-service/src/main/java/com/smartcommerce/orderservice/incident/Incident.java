package com.smartcommerce.orderservice.incident;

import com.smartcommerce.orderservice.incident.IncidentEnums.Decision;
import com.smartcommerce.orderservice.incident.IncidentEnums.IncidentCategory;
import com.smartcommerce.orderservice.incident.IncidentEnums.IncidentStatus;
import com.smartcommerce.orderservice.incident.IncidentEnums.ProposedAction;
import com.smartcommerce.orderservice.incident.IncidentEnums.Severity;
import com.smartcommerce.orderservice.order.OrderEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Maps {@code incidents}. Only order-service writes this table; triage results from ai-service
 * will arrive over REST and be stored here by this service.
 */
@Entity
@Table(name = "incidents")
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private OrderEntity order;

    @Column(name = "reported_by", nullable = false, updatable = false)
    private UUID reportedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 30)
    private IncidentCategory category;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private IncidentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", length = 10)
    private Severity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "proposed_action", length = 20)
    private ProposedAction proposedAction;

    @Column(name = "requires_human_approval", nullable = false)
    private boolean requiresHumanApproval;

    @Column(name = "triage_summary", columnDefinition = "text")
    private String triageSummary;

    @Column(name = "draft_resolution", columnDefinition = "text")
    private String draftResolution;

    @Column(name = "triage_confidence", precision = 4, scale = 3)
    private BigDecimal triageConfidence;

    @Column(name = "triage_provider", length = 20)
    private String triageProvider;

    @Column(name = "triaged_at")
    private Instant triagedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "correlation_id", length = 64, updatable = false)
    private String correlationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private Instant updatedAt;

    /** Optimistic lock: two agents deciding the same incident cannot both succeed. */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected Incident() {
    }

    public Incident(OrderEntity order, UUID reportedBy, IncidentCategory category, String description,
                    ProposedAction requestedAction, String correlationId) {
        this.order = order;
        this.reportedBy = reportedBy;
        this.category = category;
        this.description = description;
        this.proposedAction = requestedAction;
        this.requiresHumanApproval = requestedAction != null && requestedAction.requiresApproval();
        this.status = requiresHumanApproval ? IncidentStatus.PENDING_APPROVAL : IncidentStatus.OPEN;
        this.correlationId = correlationId;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public boolean isAwaitingApproval() {
        return status == IncidentStatus.PENDING_APPROVAL
                && requiresHumanApproval
                && proposedAction != null
                && proposedAction.requiresApproval();
    }

    public void applyDecision(Decision decision, Instant at) {
        if (decision == Decision.APPROVED) {
            status = IncidentStatus.APPROVED;
        } else {
            status = IncidentStatus.REJECTED;
            resolvedAt = at;
        }
    }

    public UUID getId() {
        return id;
    }

    public OrderEntity getOrder() {
        return order;
    }

    public UUID getReportedBy() {
        return reportedBy;
    }

    public IncidentCategory getCategory() {
        return category;
    }

    public String getDescription() {
        return description;
    }

    public IncidentStatus getStatus() {
        return status;
    }

    public Severity getSeverity() {
        return severity;
    }

    public ProposedAction getProposedAction() {
        return proposedAction;
    }

    public boolean isRequiresHumanApproval() {
        return requiresHumanApproval;
    }

    public String getDraftResolution() {
        return draftResolution;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
