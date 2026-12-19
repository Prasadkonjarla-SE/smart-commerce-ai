package com.smartcommerce.orderservice.incident;

import com.smartcommerce.orderservice.incident.IncidentEnums.Decision;
import com.smartcommerce.orderservice.incident.IncidentEnums.ProposedAction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.UUID;

/**
 * Maps {@code approval_audit}: insert-only. Hibernate never updates an @Immutable entity, and
 * the trg_approval_audit_append_only trigger rejects UPDATE/DELETE in the database as well.
 */
@Entity
@Immutable
@Table(name = "approval_audit")
public class ApprovalAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 20)
    private ProposedAction action;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 10)
    private Decision decision;

    @Column(name = "actor_user_id", nullable = false)
    private UUID actorUserId;

    @Column(name = "actor_role", nullable = false, length = 32)
    private String actorRole;

    @Column(name = "reason", columnDefinition = "text")
    private String reason;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "decided_at", nullable = false)
    private Instant decidedAt;

    protected ApprovalAudit() {
    }

    public ApprovalAudit(UUID incidentId, UUID orderId, ProposedAction action, Decision decision,
                         UUID actorUserId, String actorRole, String reason, String correlationId,
                         Instant decidedAt) {
        this.incidentId = incidentId;
        this.orderId = orderId;
        this.action = action;
        this.decision = decision;
        this.actorUserId = actorUserId;
        this.actorRole = actorRole;
        this.reason = reason;
        this.correlationId = correlationId;
        this.decidedAt = decidedAt;
    }

    @PrePersist
    void onCreate() {
        if (decidedAt == null) {
            decidedAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getIncidentId() {
        return incidentId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public ProposedAction getAction() {
        return action;
    }

    public Decision getDecision() {
        return decision;
    }

    public UUID getActorUserId() {
        return actorUserId;
    }

    public String getActorRole() {
        return actorRole;
    }

    public String getReason() {
        return reason;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }
}
