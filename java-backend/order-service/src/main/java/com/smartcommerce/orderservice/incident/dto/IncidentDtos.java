package com.smartcommerce.orderservice.incident.dto;

import com.smartcommerce.orderservice.incident.IncidentEnums.Decision;
import com.smartcommerce.orderservice.incident.IncidentEnums.IncidentCategory;
import com.smartcommerce.orderservice.incident.IncidentEnums.IncidentStatus;
import com.smartcommerce.orderservice.incident.IncidentEnums.ProposedAction;
import com.smartcommerce.orderservice.incident.IncidentEnums.RequestedAction;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class IncidentDtos {

    private IncidentDtos() {
    }

    /**
     * {@code requestedAction} is optional: REFUND, REPLACEMENT or CANCELLATION put the incident
     * into PENDING_APPROVAL; omit it for problems such as a late delivery (status OPEN).
     */
    public record SubmitIncidentRequest(
            @NotNull IncidentCategory category,
            RequestedAction requestedAction,
            @NotBlank @Size(max = 2000) String description) {
    }

    public record DecisionRequest(
            @NotNull Decision decision,
            @NotBlank @Size(max = 1000) String reason) {
    }

    public record DecisionResponse(
            UUID incidentId, UUID orderId, IncidentStatus status, ProposedAction action, Decision decision,
            UUID auditId, UUID decidedBy, String actorRole, String reason, Instant decidedAt) {
    }
}
