package com.smartcommerce.orderservice.incident;

import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.UUID;

/** Insert and read only: no update or delete methods are exposed for the audit trail. */
public interface ApprovalAuditRepository extends Repository<ApprovalAudit, UUID> {

    ApprovalAudit save(ApprovalAudit audit);

    List<ApprovalAudit> findByIncidentIdOrderByDecidedAtDesc(UUID incidentId);

    long countByIncidentId(UUID incidentId);
}
