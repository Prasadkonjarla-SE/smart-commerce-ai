package com.smartcommerce.orderservice.order;

import com.smartcommerce.orderservice.order.dto.OrderDtos.CreateOrderRequest;
import com.smartcommerce.orderservice.order.dto.OrderDtos.OrderDetail;
import com.smartcommerce.orderservice.order.dto.OrderDtos.OrderSummary;
import com.smartcommerce.orderservice.order.dto.OrderDtos.PageResponse;
import com.smartcommerce.orderservice.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CUSTOMER')")
    public OrderDetail create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateOrderRequest request) {
        return orderService.createOrder(CurrentUser.from(jwt).id(), request);
    }

    @GetMapping
    public PageResponse<OrderSummary> list(@AuthenticationPrincipal Jwt jwt,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return orderService.listOrders(CurrentUser.from(jwt), page, size);
    }

    @GetMapping("/{id}")
    public OrderDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return orderService.getOrder(CurrentUser.from(jwt), id);
    }
}
