package com.smartcommerce.orderservice.order.dto;

import com.smartcommerce.orderservice.incident.IncidentEnums.IncidentCategory;
import com.smartcommerce.orderservice.incident.IncidentEnums.IncidentStatus;
import com.smartcommerce.orderservice.incident.IncidentEnums.ProposedAction;
import com.smartcommerce.orderservice.incident.IncidentEnums.Severity;
import com.smartcommerce.orderservice.order.OrderEnums.OrderStatus;
import com.smartcommerce.orderservice.order.OrderEnums.PaymentMethod;
import com.smartcommerce.orderservice.order.OrderEnums.PaymentStatus;
import com.smartcommerce.orderservice.order.OrderEnums.ShipmentStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request/response records for /api/orders. Prices never come from the client. */
public final class OrderDtos {

    private OrderDtos() {
    }

    public record CreateOrderRequest(
            @NotEmpty @Size(max = 50) List<@Valid @NotNull OrderLineRequest> items,
            @NotBlank @Size(max = 500) String shippingAddress,
            @NotNull PaymentMethod paymentMethod) {
    }

    public record OrderLineRequest(
            @NotNull UUID productId,
            @NotNull @Min(1) @Max(100) Integer quantity) {
    }

    public record OrderSummary(
            UUID id, String orderNumber, UUID userId, OrderStatus status,
            BigDecimal totalAmount, String currency, Instant placedAt) {
    }

    public record OrderDetail(
            UUID id, String orderNumber, UUID userId, OrderStatus status,
            BigDecimal totalAmount, String currency, String shippingAddress, Instant placedAt,
            List<ItemView> items, List<PaymentView> payments, List<ShipmentView> shipments,
            List<IncidentView> incidents) {
    }

    public record ItemView(UUID productId, String productName, BigDecimal unitPrice, int quantity,
                           BigDecimal lineTotal) {
    }

    public record PaymentView(UUID id, PaymentMethod method, PaymentStatus status, BigDecimal amount,
                              BigDecimal refundedAmount, Instant paidAt) {
    }

    public record ShipmentView(UUID id, String carrier, String trackingNumber, ShipmentStatus status,
                               Instant shippedAt, LocalDate estimatedDelivery, Instant deliveredAt) {
    }

    public record IncidentView(UUID id, UUID orderId, IncidentCategory category, IncidentStatus status,
                               Severity severity, ProposedAction proposedAction,
                               boolean requiresHumanApproval, String description, Instant createdAt) {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }
}
