package com.smartcommerce.orderservice.incident;

import java.util.EnumSet;
import java.util.Set;

/** Enum values mirror the CHECK constraints on incidents and approval_audit in V1. */
public final class IncidentEnums {

    private IncidentEnums() {
    }

    public enum IncidentCategory { DAMAGED_ITEM, MISSING_ITEM, WRONG_ITEM, LATE_DELIVERY, PAYMENT_ISSUE, OTHER }

    public enum IncidentStatus { OPEN, TRIAGED, PENDING_APPROVAL, APPROVED, REJECTED, RESOLVED }

    public enum Severity { LOW, MEDIUM, HIGH, CRITICAL }

    public enum ProposedAction {
        REFUND, REPLACEMENT, CANCELLATION, INFORMATION_ONLY, ESCALATE;

        /** Actions that always need a SUPPORT_AGENT or ADMIN decision (chk_incidents_hitl). */
        public static final Set<ProposedAction> REQUIRE_APPROVAL = EnumSet.of(REFUND, REPLACEMENT, CANCELLATION);

        public boolean requiresApproval() {
            return REQUIRE_APPROVAL.contains(this);
        }
    }

    /** What a customer may ask for; delivery problems without a remedy omit it. */
    public enum RequestedAction {
        REFUND, REPLACEMENT, CANCELLATION;

        public ProposedAction toProposedAction() {
            return ProposedAction.valueOf(name());
        }
    }

    public enum Decision { APPROVED, REJECTED }
}
