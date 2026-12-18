package com.smartcommerce.userservice.user;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.smartcommerce.userservice.TestcontainersConfiguration;
import com.smartcommerce.userservice.observability.AuthMetrics;
import com.smartcommerce.userservice.security.JwtProperties;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests through the real servlet filters (correlation id + Spring Security),
 * controllers, JPA and a pgvector Postgres migrated by Flyway with V1 + V2.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UserAuthIntegrationTest {

    private static final String UUID_REGEX =
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";

    @Autowired
    MockMvc mvc;
    @Autowired
    MeterRegistry meterRegistry;
    @Autowired
    JwtDecoder jwtDecoder;
    @Autowired
    JwtEncoder jwtEncoder;
    @Autowired
    JwtProperties jwtProperties;
    @Autowired
    UserRepository userRepository;

    @Nested
    class Register {

        @Test
        void createsCustomerAndReturnsProfileWithToken() throws Exception {
            String email = uniqueEmail();
            MvcResult result = mvc.perform(post("/api/users/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerJson("  " + email.toUpperCase() + " ", "S3cure-pass!", "Test Customer")))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.expiresIn").value(jwtProperties.expirationMs() / 1000))
                    .andExpect(jsonPath("$.accessToken", not(emptyOrNullString())))
                    .andExpect(jsonPath("$.user.id").isNotEmpty())
                    .andExpect(jsonPath("$.user.email").value(email))
                    .andExpect(jsonPath("$.user.fullName").value("Test Customer"))
                    .andExpect(jsonPath("$.user.roles", containsInAnyOrder("CUSTOMER")))
                    .andExpect(jsonPath("$.user.createdAt").isNotEmpty())
                    .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                    .andReturn();

            String body = result.getResponse().getContentAsString();
            String userId = JsonPath.read(body, "$.user.id");

            // Token carries userId, email and roles and validates with the service's own decoder.
            Jwt jwt = jwtDecoder.decode(JsonPath.read(body, "$.accessToken"));
            assertThat(jwt.getSubject()).isEqualTo(userId);
            assertThat(jwt.getClaimAsString("userId")).isEqualTo(userId);
            assertThat(jwt.getClaimAsString("email")).isEqualTo(email);
            assertThat(jwt.getClaimAsStringList("roles")).containsExactly("CUSTOMER");
            assertThat(jwt.getClaimAsString("iss")).isEqualTo(jwtProperties.issuer());
            assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");

            // Password is stored as a BCrypt hash, never in plain text.
            UserAccount saved = userRepository.findById(UUID.fromString(userId)).orElseThrow();
            assertThat(saved.getPasswordHash()).startsWith("$2a$").doesNotContain("S3cure-pass!");
        }

        @Test
        void ignoresClientSuppliedRolesAndAlwaysAssignsCustomer() throws Exception {
            String json = """
                    {"email":"%s","password":"S3cure-pass!","fullName":"Sneaky","roles":["ADMIN"]}
                    """.formatted(uniqueEmail());
            mvc.perform(post("/api/users/register").contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.user.roles", containsInAnyOrder("CUSTOMER")));
        }

        @Test
        void duplicateEmailReturns409ProblemDetail() throws Exception {
            String email = uniqueEmail();
            register(email, "S3cure-pass!");
            double conflictsBefore = counter(AuthMetrics.REGISTRATION, "conflict");

            // Same address in a different case is still a duplicate.
            mvc.perform(post("/api/users/register")
                            .header("X-Request-Id", "dup-test-123")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerJson(email.toUpperCase(), "Another-pass1", "Someone Else")))
                    .andExpect(status().isConflict())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(header().string("X-Request-Id", "dup-test-123"))
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.title").value("Email already registered"))
                    .andExpect(jsonPath("$.detail").value("An account with this email already exists."))
                    .andExpect(jsonPath("$.correlationId").value("dup-test-123"))
                    .andExpect(jsonPath("$.trace").doesNotExist())
                    .andExpect(jsonPath("$.exception").doesNotExist());

            assertThat(counter(AuthMetrics.REGISTRATION, "conflict")).isEqualTo(conflictsBefore + 1);
        }

        @Test
        void invalidPayloadReturns400WithFieldErrors() throws Exception {
            mvc.perform(post("/api/users/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(registerJson("not-an-email", "short", "")))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.title").value("Validation failed"))
                    .andExpect(jsonPath("$.errors[*].field", hasItems("email", "password", "fullName")))
                    .andExpect(jsonPath("$.correlationId").isNotEmpty())
                    // Rejected values (e.g. the attempted password) are never echoed back.
                    .andExpect(content().string(not(org.hamcrest.Matchers.containsString("short\""))));
        }

        @Test
        void malformedJsonReturns400ProblemDetailWithoutInternals() throws Exception {
            mvc.perform(post("/api/users/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\": "))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.correlationId").isNotEmpty())
                    .andExpect(jsonPath("$.trace").doesNotExist());
        }
    }

    @Nested
    class Login {

        @Test
        void validCredentialsReturnTokenAndCountSuccess() throws Exception {
            String email = uniqueEmail();
            register(email, "Correct-horse-1");
            double before = counter(AuthMetrics.LOGIN, "success");

            String body = mvc.perform(post("/api/users/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson(email, "Correct-horse-1")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.user.email").value(email))
                    .andExpect(jsonPath("$.user.roles", containsInAnyOrder("CUSTOMER")))
                    .andReturn().getResponse().getContentAsString();

            assertThat(jwtDecoder.decode(JsonPath.read(body, "$.accessToken")).getClaimAsString("email"))
                    .isEqualTo(email);
            assertThat(counter(AuthMetrics.LOGIN, "success")).isEqualTo(before + 1);

            UUID id = UUID.fromString(JsonPath.read(body, "$.user.id"));
            assertThat(userRepository.findById(id).orElseThrow().getLastLoginAt()).isNotNull();
        }

        @Test
        void seededSupportAgentFromV2CanLogIn() throws Exception {
            // Proves the pgcrypto-generated $2a$ hashes in V2 work with Spring's BCryptPasswordEncoder.
            mvc.perform(post("/api/users/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("agent@smartcommerce.test", "Agent@123")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.user.id").value("a0000000-0000-4000-8000-000000000003"))
                    .andExpect(jsonPath("$.user.roles", containsInAnyOrder("SUPPORT_AGENT")));
        }

        @Test
        void wrongPasswordReturns401AndCountsFailure() throws Exception {
            String email = uniqueEmail();
            register(email, "Correct-horse-1");
            double before = counter(AuthMetrics.LOGIN, "failure");

            mvc.perform(post("/api/users/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson(email, "wrong-password")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value(UserService.INVALID_CREDENTIALS))
                    .andExpect(jsonPath("$.correlationId").isNotEmpty())
                    .andExpect(jsonPath("$.accessToken").doesNotExist());

            assertThat(counter(AuthMetrics.LOGIN, "failure")).isEqualTo(before + 1);
        }

        @Test
        void unknownEmailGetsTheSameResponseAsWrongPassword() throws Exception {
            double before = counter(AuthMetrics.LOGIN, "failure");
            mvc.perform(post("/api/users/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson(uniqueEmail(), "whatever-123")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value(UserService.INVALID_CREDENTIALS));
            assertThat(counter(AuthMetrics.LOGIN, "failure")).isEqualTo(before + 1);
        }
    }

    @Nested
    class Me {

        @Test
        void returnsCurrentUserForValidToken() throws Exception {
            String token = loginToken("admin@smartcommerce.test", "Admin@123");
            mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value("a0000000-0000-4000-8000-000000000004"))
                    .andExpect(jsonPath("$.email").value("admin@smartcommerce.test"))
                    .andExpect(jsonPath("$.fullName").value("Alex Admin"))
                    .andExpect(jsonPath("$.roles", containsInAnyOrder("ADMIN")))
                    .andExpect(jsonPath("$.passwordHash").doesNotExist());
        }

        @Test
        void withoutTokenReturns401ProblemDetail() throws Exception {
            mvc.perform(get("/api/users/me"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpect(header().string("X-Request-Id", org.hamcrest.Matchers.matchesPattern(UUID_REGEX)))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.correlationId").isNotEmpty());
        }

        @Test
        void tokenSignedWithAnotherKeyIsRejected() throws Exception {
            JwtEncoder attacker = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(
                    "an-attackers-own-secret-key-that-is-long-enough".getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256")));
            String forged = token(attacker, Instant.now().plusSeconds(600), List.of("ADMIN"));

            mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + forged))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.detail").value("A valid bearer token is required."));
        }

        @Test
        void expiredTokenIsRejected() throws Exception {
            String expired = token(jwtEncoder, Instant.now().minusSeconds(3600), List.of("ADMIN"));
            mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void garbageTokenIsRejected() throws Exception {
            mvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.jwt"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        }

        private String token(JwtEncoder encoder, Instant expiresAt, List<String> roles) {
            String adminId = "a0000000-0000-4000-8000-000000000004";
            JwtClaimsSet claims = JwtClaimsSet.builder()
                    .issuer(jwtProperties.issuer())
                    .subject(adminId)
                    .issuedAt(expiresAt.minusSeconds(3600))
                    .expiresAt(expiresAt)
                    .claim("userId", adminId)
                    .claim("roles", roles)
                    .build();
            JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
            return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        }
    }

    @Nested
    class CorrelationId {

        @Test
        void echoesSafeIncomingRequestId() throws Exception {
            mvc.perform(post("/api/users/login")
                            .header("X-Request-Id", "req-abc-123")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(loginJson("customer@smartcommerce.test", "Customer@123")))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-Request-Id", "req-abc-123"));
        }

        @Test
        void replacesUnsafeRequestIdWithGeneratedUuid() throws Exception {
            mvc.perform(get("/api/users/me").header("X-Request-Id", "bad id; DROP TABLE users"))
                    .andExpect(header().string("X-Request-Id", org.hamcrest.Matchers.matchesPattern(UUID_REGEX)));
        }
    }

    // --- helpers -----------------------------------------------------------------------------

    private static String uniqueEmail() {
        return "it-" + UUID.randomUUID() + "@example.test";
    }

    private static String registerJson(String email, String password, String fullName) {
        return """
                {"email":"%s","password":"%s","fullName":"%s"}
                """.formatted(email, password, fullName);
    }

    private static String loginJson(String email, String password) {
        return """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
    }

    private void register(String email, String password) throws Exception {
        mvc.perform(post("/api/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson(email, password, "Integration Test")))
                .andExpect(status().isCreated());
    }

    private String loginToken(String email, String password) throws Exception {
        String body = mvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(email, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private double counter(String name, String outcome) {
        return meterRegistry.get(name).tag(AuthMetrics.OUTCOME, outcome).counter().count();
    }
}
