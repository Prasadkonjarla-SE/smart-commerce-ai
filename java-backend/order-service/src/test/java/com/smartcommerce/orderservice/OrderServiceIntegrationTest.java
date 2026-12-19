package com.smartcommerce.orderservice;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.smartcommerce.orderservice.messaging.Events;
import com.smartcommerce.orderservice.observability.OrderMetrics;
import com.smartcommerce.orderservice.security.JwtProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End to end through the correlation-id filter, Spring Security (JWT + @PreAuthorize), JPA on a
 * Flyway-migrated pgvector Postgres, and Kafka (embedded broker). Uses the V2 seed accounts,
 * products and orders; each test creates its own orders/incidents so tests stay independent.
 */
@SpringBootTest(properties = "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@EmbeddedKafka(partitions = 1, topics = {Events.ORDER_TOPIC, Events.INCIDENT_TOPIC})
class OrderServiceIntegrationTest {

    // V2 seed data
    static final String CUSTOMER_1 = "a0000000-0000-4000-8000-000000000001";
    static final String CUSTOMER_2 = "a0000000-0000-4000-8000-000000000002";
    static final String AGENT = "a0000000-0000-4000-8000-000000000003";
    static final String ADMIN = "a0000000-0000-4000-8000-000000000004";
    static final String POWER_BANK = "b0000000-0000-4000-8000-000000000004";  // INR 1899
    static final String EARBUDS = "b0000000-0000-4000-8000-000000000002";     // INR 2499
    static final String T_SHIRT = "b0000000-0000-4000-8000-000000000007";     // INR 699
    static final String YOGA_MAT = "b0000000-0000-4000-8000-000000000012";    // stock 0
    static final String ORDER_101_CUSTOMER_1_DELIVERED = "c0000000-0000-4000-8000-000000000101";
    static final String ORDER_103_CUSTOMER_2 = "c0000000-0000-4000-8000-000000000103";
    static final String ORDER_104_CUSTOMER_2_DELIVERED = "c0000000-0000-4000-8000-000000000104";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MeterRegistry meterRegistry;
    @Autowired
    EmbeddedKafkaBroker broker;
    @Autowired
    JwtProperties jwtProperties;

    // ---------------------------------------------------------------- orders

    @Test
    void customerCreatesOrderStockIsReservedPaymentCapturedAndEventCarriesRequestId() throws Exception {
        int powerBankBefore = stock(POWER_BANK);
        int earbudsBefore = stock(EARBUDS);
        double createdBefore = counter(OrderMetrics.ORDERS_CREATED, "payment_method", "CARD");

        // Duplicate power-bank lines are merged: 2 + 1 = 3 units.
        String body = mvc.perform(asCustomer1(post("/api/orders"))
                        .header("X-Request-Id", "it-order-create-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson("CARD", line(POWER_BANK, 2), line(EARBUDS, 1), line(POWER_BANK, 1))))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Request-Id", "it-order-create-1"))
                .andExpect(jsonPath("$.userId").value(CUSTOMER_1))
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.totalAmount").value(8196.00))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.orderNumber").value(org.hamcrest.Matchers.startsWith("SC-")))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.payments[0].method").value("CARD"))
                .andExpect(jsonPath("$.payments[0].status").value("CAPTURED"))
                .andReturn().getResponse().getContentAsString();
        String orderId = JsonPath.read(body, "$.id");

        assertThat(stock(POWER_BANK)).isEqualTo(powerBankBefore - 3);
        assertThat(stock(EARBUDS)).isEqualTo(earbudsBefore - 1);
        assertThat(jdbc.queryForObject("select total_amount from orders where id = ?::uuid",
                java.math.BigDecimal.class, orderId)).isEqualByComparingTo("8196.00");
        assertThat(counter(OrderMetrics.ORDERS_CREATED, "payment_method", "CARD")).isEqualTo(createdBefore + 1);

        ConsumerRecord<String, String> event = consume(Events.ORDER_TOPIC, orderId);
        assertThat(kafkaHeader(event, "X-Request-Id")).isEqualTo("it-order-create-1");
        assertThat(event.headers().lastHeader("__TypeId__")).isNull();
        assertThat(JsonPath.<String>read(event.value(), "$.eventType")).isEqualTo("ORDER_CREATED");
        assertThat(JsonPath.<String>read(event.value(), "$.eventId")).isNotBlank();
        assertThat(JsonPath.<String>read(event.value(), "$.userId")).isEqualTo(CUSTOMER_1);
        assertThat(JsonPath.<String>read(event.value(), "$.paymentStatus")).isEqualTo("CAPTURED");
        assertThat(JsonPath.<List<?>>read(event.value(), "$.items")).hasSize(2);
    }

    @Test
    void cashOnDeliveryOrderIsPendingWithPendingPayment() throws Exception {
        mvc.perform(asCustomer1(post("/api/orders"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson("COD", line(T_SHIRT, 2))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalAmount").value(1398.00))
                .andExpect(jsonPath("$.payments[0].status").value("PENDING"))
                .andExpect(jsonPath("$.payments[0].paidAt").doesNotExist());
    }

    @Test
    void insufficientStockReturns409AndRollsBackEveryReservation() throws Exception {
        int earbudsBefore = stock(EARBUDS);
        long ordersBefore = ordersOf(CUSTOMER_1);

        mvc.perform(asCustomer1(post("/api/orders"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson("UPI", line(EARBUDS, 1), line(YOGA_MAT, 1))))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.productId").value(YOGA_MAT))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());

        assertThat(stock(EARBUDS)).as("earbuds reservation rolled back").isEqualTo(earbudsBefore);
        assertThat(stock(YOGA_MAT)).isZero();
        assertThat(ordersOf(CUSTOMER_1)).isEqualTo(ordersBefore);
    }

    @Test
    void unknownProductReturns404() throws Exception {
        String unknown = UUID.randomUUID().toString();
        mvc.perform(asCustomer1(post("/api/orders"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson("CARD", line(unknown, 1))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.productId").value(unknown));
    }

    @Test
    void invalidOrderReturns400WithFieldErrors() throws Exception {
        mvc.perform(asCustomer1(post("/api/orders"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[],"shippingAddress":"","paymentMethod":"CARD"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("items")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("shippingAddress")));
    }

    @Test
    void onlyCustomersCanPlaceOrders() throws Exception {
        mvc.perform(asAgent(post("/api/orders"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson("CARD", line(T_SHIRT, 1))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void requestsWithoutTokenAreRejected() throws Exception {
        mvc.perform(get("/api/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @Test
    void customersSeeOnlyTheirOwnOrders() throws Exception {
        mvc.perform(as(CUSTOMER_2, "CUSTOMER", get("/api/orders")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].userId", everyItem(org.hamcrest.Matchers.is(CUSTOMER_2))))
                .andExpect(jsonPath("$.content[*].orderNumber", hasItem("SC-2026-000103")))
                .andExpect(jsonPath("$.content[*].orderNumber", not(hasItem("SC-2026-000101"))));

        // Another customer's order looks like it does not exist.
        mvc.perform(asCustomer1(get("/api/orders/" + ORDER_103_CUSTOMER_2)))
                .andExpect(status().isNotFound());
    }

    @Test
    void staffCanSeeAnyOrder() throws Exception {
        mvc.perform(asAgent(get("/api/orders/" + ORDER_103_CUSTOMER_2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(CUSTOMER_2))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.payments[0].status").value("REFUNDED"))
                .andExpect(jsonPath("$.incidents[0].proposedAction").value("CANCELLATION"));

        mvc.perform(as(ADMIN, "ADMIN", get("/api/orders").param("size", "100")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].userId", hasItem(CUSTOMER_1)))
                .andExpect(jsonPath("$.content[*].userId", hasItem(CUSTOMER_2)));

        // Seeded shipment is mapped and returned.
        mvc.perform(asAgent(get("/api/orders/" + ORDER_101_CUSTOMER_1_DELIVERED)))
                .andExpect(jsonPath("$.shipments[0].carrier").value("BlueDart"))
                .andExpect(jsonPath("$.shipments[0].status").value("DELIVERED"));
    }

    // ------------------------------------------------------------- incidents

    @Test
    void customerSubmitsRefundIncidentWhichAwaitsHumanApproval() throws Exception {
        String body = mvc.perform(asCustomer1(post("/api/orders/" + ORDER_101_CUSTOMER_1_DELIVERED + "/incidents"))
                        .header("X-Request-Id", "it-incident-submit-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(incidentJson("DAMAGED_ITEM", "REFUND", "Power bank stopped charging after a day.")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.proposedAction").value("REFUND"))
                .andExpect(jsonPath("$.requiresHumanApproval").value(true))
                .andReturn().getResponse().getContentAsString();
        String incidentId = JsonPath.read(body, "$.id");

        assertThat(jdbc.queryForObject("select correlation_id from incidents where id = ?::uuid",
                String.class, incidentId)).isEqualTo("it-incident-submit-1");

        ConsumerRecord<String, String> event = consume(Events.INCIDENT_TOPIC, incidentId);
        assertThat(kafkaHeader(event, "X-Request-Id")).isEqualTo("it-incident-submit-1");
        assertThat(JsonPath.<String>read(event.value(), "$.eventType")).isEqualTo("INCIDENT_SUBMITTED");
        assertThat(JsonPath.<String>read(event.value(), "$.category")).isEqualTo("DAMAGED_ITEM");
        assertThat(JsonPath.<Boolean>read(event.value(), "$.requiresHumanApproval")).isTrue();
    }

    @Test
    void deliveryIssueWithoutRemedyIsOpenAndNeedsNoApproval() throws Exception {
        mvc.perform(asCustomer1(post("/api/orders/" + ORDER_101_CUSTOMER_1_DELIVERED + "/incidents"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"category":"LATE_DELIVERY","description":"Courier left it with a neighbour."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.requiresHumanApproval").value(false));
    }

    @Test
    void incidentRulesForOwnershipCancellationAndRole() throws Exception {
        // Not your order: 404.
        mvc.perform(asCustomer1(post("/api/orders/" + ORDER_104_CUSTOMER_2_DELIVERED + "/incidents"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(incidentJson("WRONG_ITEM", "REFUND", "Not mine")))
                .andExpect(status().isNotFound());
        // Delivered orders cannot be cancelled: 409.
        mvc.perform(asCustomer1(post("/api/orders/" + ORDER_101_CUSTOMER_1_DELIVERED + "/incidents"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(incidentJson("OTHER", "CANCELLATION", "Changed my mind")))
                .andExpect(status().isConflict());
        // Staff do not submit customer incidents: 403.
        mvc.perform(asAgent(post("/api/orders/" + ORDER_101_CUSTOMER_1_DELIVERED + "/incidents"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(incidentJson("OTHER", "REFUND", "On behalf")))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------- decisions

    @Test
    void customerCannotApproveIncidents() throws Exception {
        String incidentId = submitIncident("REFUND");

        mvc.perform(asCustomer1(post("/api/orders/incidents/" + incidentId + "/decision"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decisionJson("APPROVED", "Approving my own refund")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));

        assertThat(auditRows(incidentId)).isZero();
        assertThat(incidentStatus(incidentId)).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void agentApprovalIsAuditedPublishedAndCannotBeRepeated() throws Exception {
        String incidentId = submitIncident("REPLACEMENT");
        double before = counter(OrderMetrics.INCIDENT_DECISIONS, "decision", "APPROVED", "role", "SUPPORT_AGENT");

        String body = mvc.perform(asAgent(post("/api/orders/incidents/" + incidentId + "/decision"))
                        .header("X-Request-Id", "it-decision-approve-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decisionJson("APPROVED", "Photos confirm the damage; replacement approved.")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.action").value("REPLACEMENT"))
                .andExpect(jsonPath("$.decision").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value(AGENT))
                .andExpect(jsonPath("$.actorRole").value("SUPPORT_AGENT"))
                .andReturn().getResponse().getContentAsString();
        String auditId = JsonPath.read(body, "$.auditId");

        Map<String, Object> audit = jdbc.queryForMap("select * from approval_audit where id = ?::uuid", auditId);
        assertThat(audit.get("incident_id").toString()).isEqualTo(incidentId);
        assertThat(audit.get("order_id").toString()).isEqualTo(ORDER_101_CUSTOMER_1_DELIVERED);
        assertThat(audit.get("action")).isEqualTo("REPLACEMENT");
        assertThat(audit.get("decision")).isEqualTo("APPROVED");
        assertThat(audit.get("actor_user_id").toString()).isEqualTo(AGENT);
        assertThat(audit.get("actor_role")).isEqualTo("SUPPORT_AGENT");
        assertThat(audit.get("reason")).isEqualTo("Photos confirm the damage; replacement approved.");
        assertThat(audit.get("correlation_id")).isEqualTo("it-decision-approve-1");
        assertThat(incidentStatus(incidentId)).isEqualTo("APPROVED");
        assertThat(counter(OrderMetrics.INCIDENT_DECISIONS, "decision", "APPROVED", "role", "SUPPORT_AGENT"))
                .isEqualTo(before + 1);

        ConsumerRecord<String, String> event = consumeOfType(Events.INCIDENT_TOPIC, incidentId, "INCIDENT_DECISION");
        assertThat(kafkaHeader(event, "X-Request-Id")).isEqualTo("it-decision-approve-1");
        assertThat(JsonPath.<String>read(event.value(), "$.auditId")).isEqualTo(auditId);
        assertThat(JsonPath.<String>read(event.value(), "$.decision")).isEqualTo("APPROVED");
        assertThat(JsonPath.<String>read(event.value(), "$.actorRole")).isEqualTo("SUPPORT_AGENT");

        // A decided incident cannot be decided again.
        mvc.perform(as(ADMIN, "ADMIN", post("/api/orders/incidents/" + incidentId + "/decision"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decisionJson("REJECTED", "Second opinion")))
                .andExpect(status().isConflict());
        assertThat(auditRows(incidentId)).isEqualTo(1);
    }

    @Test
    void adminRejectionIsRecordedWithAdminRole() throws Exception {
        String incidentId = submitIncident("REFUND");

        mvc.perform(as(ADMIN, "ADMIN", post("/api/orders/incidents/" + incidentId + "/decision"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decisionJson("REJECTED", "Outside the return window.")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.actorRole").value("ADMIN"));

        assertThat(jdbc.queryForObject("select actor_role from approval_audit where incident_id = ?::uuid",
                String.class, incidentId)).isEqualTo("ADMIN");
        assertThat(jdbc.queryForObject("select resolved_at is not null from incidents where id = ?::uuid",
                Boolean.class, incidentId)).isTrue();
    }

    @Test
    void incidentWithoutPendingActionCannotBeDecided() throws Exception {
        String incidentId = submitIncident(null);
        mvc.perform(asAgent(post("/api/orders/incidents/" + incidentId + "/decision"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decisionJson("APPROVED", "Nothing to approve")))
                .andExpect(status().isConflict());
        mvc.perform(asAgent(post("/api/orders/incidents/" + UUID.randomUUID() + "/decision"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(decisionJson("APPROVED", "Unknown")))
                .andExpect(status().isNotFound());
    }

    @Test
    void approvalAuditIsAppendOnlyInTheDatabase() {
        // V1's trigger rejects UPDATE/DELETE even for direct SQL (seeded audit rows exist).
        assertThatThrownBy(() -> jdbc.update("update approval_audit set reason = 'tampered'"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from approval_audit"))
                .hasMessageContaining("append-only");
    }

    // --------------------------------------------------------------- helpers

    private String submitIncident(String requestedAction) throws Exception {
        String json = requestedAction == null
                ? "{\"category\":\"OTHER\",\"description\":\"Question about my order\"}"
                : incidentJson("DAMAGED_ITEM", requestedAction, "Arrived damaged");
        String body = mvc.perform(asCustomer1(post("/api/orders/" + ORDER_101_CUSTOMER_1_DELIVERED + "/incidents"))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private MockHttpServletRequestBuilder asCustomer1(MockHttpServletRequestBuilder request) {
        return as(CUSTOMER_1, "CUSTOMER", request);
    }

    private MockHttpServletRequestBuilder asAgent(MockHttpServletRequestBuilder request) {
        return as(AGENT, "SUPPORT_AGENT", request);
    }

    /** A token exactly like user-service issues: HS256, same secret and issuer, userId + roles claims. */
    private MockHttpServletRequestBuilder as(String userId, String role, MockHttpServletRequestBuilder request) {
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(
                jwtProperties.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProperties.issuer())
                .subject(userId)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .claim("userId", userId)
                .claim("email", "test@smartcommerce.test")
                .claim("roles", List.of(role))
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).type("JWT").build(), claims)).getTokenValue();
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private static String line(String productId, int quantity) {
        return "{\"productId\":\"" + productId + "\",\"quantity\":" + quantity + "}";
    }

    private static String orderJson(String paymentMethod, String... lines) {
        return """
                {"items":[%s],"shippingAddress":"12 MG Road, Bengaluru","paymentMethod":"%s"}
                """.formatted(String.join(",", lines), paymentMethod);
    }

    private static String incidentJson(String category, String action, String description) {
        return """
                {"category":"%s","requestedAction":"%s","description":"%s"}
                """.formatted(category, action, description);
    }

    private static String decisionJson(String decision, String reason) {
        return """
                {"decision":"%s","reason":"%s"}
                """.formatted(decision, reason);
    }

    private int stock(String productId) {
        return jdbc.queryForObject("select stock_quantity from products where id = ?::uuid", Integer.class, productId);
    }

    private long ordersOf(String userId) {
        return jdbc.queryForObject("select count(*) from orders where user_id = ?::uuid", Long.class, userId);
    }

    private long auditRows(String incidentId) {
        return jdbc.queryForObject("select count(*) from approval_audit where incident_id = ?::uuid",
                Long.class, incidentId);
    }

    private String incidentStatus(String incidentId) {
        return jdbc.queryForObject("select status from incidents where id = ?::uuid", String.class, incidentId);
    }

    private double counter(String name, String... tags) {
        Counter c = meterRegistry.find(name).tags(tags).counter();
        return c == null ? 0 : c.count();
    }

    private ConsumerRecord<String, String> consume(String topic, String key) {
        return consumeOfType(topic, key, null);
    }

    /** Reads the topic from the beginning with a fresh group and returns the first match. */
    private ConsumerRecord<String, String> consumeOfType(String topic, String key, String eventType) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                ConsumerConfig.GROUP_ID_CONFIG, "it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(topic));
            long deadline = System.currentTimeMillis() + 20_000;
            while (System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(500))) {
                    if (key.equals(r.key()) && (eventType == null
                            || eventType.equals(JsonPath.read(r.value(), "$.eventType")))) {
                        return r;
                    }
                }
            }
        }
        throw new AssertionError("No " + (eventType == null ? "event" : eventType) + " with key " + key + " on " + topic);
    }

    private static String kafkaHeader(ConsumerRecord<String, String> record, String name) {
        Header h = record.headers().lastHeader(name);
        return h == null ? null : new String(h.value(), StandardCharsets.UTF_8);
    }
}
