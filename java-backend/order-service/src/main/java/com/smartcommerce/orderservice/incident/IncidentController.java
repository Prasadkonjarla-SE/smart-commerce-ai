package com.smartcommerce.orderservice.incident;

import com.smartcommerce.orderservice.incident.dto.IncidentDtos.DecisionRequest;
import com.smartcommerce.orderservice.incident.dto.IncidentDtos.DecisionResponse;
import com.smartcommerce.orderservice.incident.dto.IncidentDtos.SubmitIncidentRequest;
import com.smartcommerce.orderservice.order.dto.OrderDtos.IncidentView;
import com.smartcommerce.orderservice.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class IncidentController {

    private final IncidentService incidentService;

    public IncidentController(IncidentService incidentService) {
        this.incidentService = incidentService;
    }

    @PostMapping("/{orderId}/incidents")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CUSTOMER')")
    public IncidentView submit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID orderId,
                               @Valid @RequestBody SubmitIncidentRequest request) {
        return incidentService.submit(CurrentUser.from(jwt), orderId, request);
    }

    @PostMapping("/incidents/{incidentId}/decision")
    @PreAuthorize("hasAnyRole('SUPPORT_AGENT', 'ADMIN')")
    public DecisionResponse decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID incidentId,
                                   @Valid @RequestBody DecisionRequest request) {
        return incidentService.decide(CurrentUser.from(jwt), incidentId, request);
    }
}
