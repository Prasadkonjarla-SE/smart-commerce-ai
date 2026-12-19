package com.smartcommerce.orderservice.order;

import com.smartcommerce.orderservice.catalog.CatalogProduct;
import com.smartcommerce.orderservice.catalog.CatalogProductRepository;
import com.smartcommerce.orderservice.error.ConflictException;
import com.smartcommerce.orderservice.error.NotFoundException;
import com.smartcommerce.orderservice.incident.Incident;
import com.smartcommerce.orderservice.incident.IncidentRepository;
import com.smartcommerce.orderservice.messaging.EventOutbox;
import com.smartcommerce.orderservice.messaging.Events;
import com.smartcommerce.orderservice.observability.OrderMetrics;
import com.smartcommerce.orderservice.order.OrderEnums.OrderStatus;
import com.smartcommerce.orderservice.order.OrderEnums.PaymentMethod;
import com.smartcommerce.orderservice.order.OrderEnums.PaymentStatus;
import com.smartcommerce.orderservice.order.dto.OrderDtos.CreateOrderRequest;
import com.smartcommerce.orderservice.order.dto.OrderDtos.IncidentView;
import com.smartcommerce.orderservice.order.dto.OrderDtos.ItemView;
import com.smartcommerce.orderservice.order.dto.OrderDtos.OrderDetail;
import com.smartcommerce.orderservice.order.dto.OrderDtos.OrderLineRequest;
import com.smartcommerce.orderservice.order.dto.OrderDtos.OrderSummary;
import com.smartcommerce.orderservice.order.dto.OrderDtos.PageResponse;
import com.smartcommerce.orderservice.order.dto.OrderDtos.PaymentView;
import com.smartcommerce.orderservice.order.dto.OrderDtos.ShipmentView;
import com.smartcommerce.orderservice.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final OrderRepository orders;
    private final CatalogProductRepository catalog;
    private final IncidentRepository incidents;
    private final EventOutbox outbox;
    private final OrderMetrics metrics;

    public OrderService(OrderRepository orders, CatalogProductRepository catalog, IncidentRepository incidents,
                        EventOutbox outbox, OrderMetrics metrics) {
        this.orders = orders;
        this.catalog = catalog;
        this.incidents = incidents;
        this.outbox = outbox;
        this.metrics = metrics;
    }

    /**
     * Prices the order from the catalog, reserves stock atomically and records the payment, all
     * in one transaction: any failure rolls back every stock decrement. ORDER_CREATED is
     * published only after commit.
     */
    @Transactional
    public OrderDetail createOrder(UUID customerId, CreateOrderRequest request) {
        // Merge duplicate lines; a sorted map also fixes the lock order across concurrent orders.
        Map<UUID, Integer> quantities = new TreeMap<>();
        for (OrderLineRequest line : request.items()) {
            quantities.merge(line.productId(), line.quantity(), Integer::sum);
        }

        Map<UUID, CatalogProduct> products = catalog.findAllById(quantities.keySet()).stream()
                .collect(Collectors.toMap(CatalogProduct::getId, Function.identity()));
        for (UUID productId : quantities.keySet()) {
            CatalogProduct product = products.get(productId);
            if (product == null || !product.isActive()) {
                metrics.orderRejected("product_unavailable");
                throw new NotFoundException("Product not found or no longer available.",
                        Map.of("productId", productId));
            }
        }

        for (Map.Entry<UUID, Integer> entry : quantities.entrySet()) {
            if (catalog.reserveStock(entry.getKey(), entry.getValue()) == 0) {
                metrics.orderRejected("insufficient_stock");
                throw new ConflictException("Not enough stock for one of the products.",
                        Map.of("productId", entry.getKey()));
            }
        }

        OrderEntity order = new OrderEntity(newOrderNumber(), customerId, request.shippingAddress().trim());
        quantities.forEach((productId, qty) -> {
            CatalogProduct p = products.get(productId);
            order.addItem(new OrderItem(order, productId, p.getName(), p.getPrice(), qty));
        });

        // Mock payment step: no external gateway yet. COD is paid on delivery.
        PaymentMethod method = request.paymentMethod();
        if (method == PaymentMethod.COD) {
            order.addPayment(new Payment(order, order.getTotalAmount(), method, PaymentStatus.PENDING, null, null));
            order.setStatus(OrderStatus.PENDING);
        } else {
            order.addPayment(new Payment(order, order.getTotalAmount(), method, PaymentStatus.CAPTURED,
                    "mock_" + UUID.randomUUID().toString().substring(0, 12), Instant.now()));
            order.setStatus(OrderStatus.PAID);
        }

        orders.save(order);

        Payment payment = order.getPayments().getFirst();
        List<Events.OrderCreated.Line> lines = order.getItems().stream()
                .map(i -> new Events.OrderCreated.Line(i.getProductId(), i.getQuantity(), i.getUnitPrice()))
                .toList();
        outbox.publishAfterCommit(Events.ORDER_TOPIC, order.getId().toString(),
                Events.OrderCreated.of(order.getId(), order.getOrderNumber(), customerId, order.getStatus().name(),
                        order.getTotalAmount(), order.getCurrency(), method.name(), payment.getStatus().name(), lines));

        metrics.orderCreated(method.name());
        log.info("Order {} created ({} line(s), status {})", order.getId(), lines.size(), order.getStatus());
        return toDetail(order, List.of());
    }

    /** Customers see their own orders; SUPPORT_AGENT and ADMIN see all. Newest first. */
    @Transactional(readOnly = true)
    public PageResponse<OrderSummary> listOrders(CurrentUser user, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "placedAt"));
        Page<OrderEntity> result = user.isStaff()
                ? orders.findAll(pageable)
                : orders.findByUserId(user.id(), pageable);
        List<OrderSummary> content = result.getContent().stream()
                .map(o -> new OrderSummary(o.getId(), o.getOrderNumber(), o.getUserId(), o.getStatus(),
                        o.getTotalAmount(), o.getCurrency(), o.getPlacedAt()))
                .toList();
        return new PageResponse<>(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    /** 404 (not 403) for another customer's order, so ids of other orders are not revealed. */
    @Transactional(readOnly = true)
    public OrderDetail getOrder(CurrentUser user, UUID orderId) {
        OrderEntity order = findVisibleOrder(user, orderId);
        return toDetail(order, incidents.findByOrder_IdOrderByCreatedAtDesc(orderId));
    }

    OrderEntity findVisibleOrder(CurrentUser user, UUID orderId) {
        OrderEntity order = orders.findById(orderId).orElseThrow(OrderService::orderNotFound);
        if (!user.isStaff() && !order.getUserId().equals(user.id())) {
            throw orderNotFound();
        }
        return order;
    }

    public static NotFoundException orderNotFound() {
        return new NotFoundException("Order not found.");
    }

    private static String newOrderNumber() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "SC-" + Year.now(ZoneOffset.UTC) + "-" + suffix;
    }

    private static OrderDetail toDetail(OrderEntity o, List<Incident> orderIncidents) {
        return new OrderDetail(o.getId(), o.getOrderNumber(), o.getUserId(), o.getStatus(), o.getTotalAmount(),
                o.getCurrency(), o.getShippingAddress(), o.getPlacedAt(),
                o.getItems().stream().map(i -> new ItemView(i.getProductId(), i.getProductName(), i.getUnitPrice(),
                        i.getQuantity(), i.lineTotal())).toList(),
                o.getPayments().stream().map(p -> new PaymentView(p.getId(), p.getMethod(), p.getStatus(),
                        p.getAmount(), p.getRefundedAmount(), p.getPaidAt())).toList(),
                o.getShipments().stream().map(s -> new ShipmentView(s.getId(), s.getCarrier(), s.getTrackingNumber(),
                        s.getStatus(), s.getShippedAt(), s.getEstimatedDelivery(), s.getDeliveredAt())).toList(),
                orderIncidents.stream().map(OrderService::toIncidentView).toList());
    }

    public static IncidentView toIncidentView(Incident i) {
        return new IncidentView(i.getId(), i.getOrder().getId(), i.getCategory(), i.getStatus(), i.getSeverity(),
                i.getProposedAction(), i.isRequiresHumanApproval(), i.getDescription(), i.getCreatedAt());
    }
}
