package com.smartcommerce.userservice.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Low-cardinality auth counters. Micrometer names use dots; Prometheus renders them as
 * {@code auth_login_total{outcome="success|failure"}} and
 * {@code auth_registration_total{outcome="success|conflict"}}.
 * Never tag with user ids or emails.
 */
@Component
public class AuthMetrics {

    public static final String LOGIN = "auth.login";
    public static final String REGISTRATION = "auth.registration";
    public static final String OUTCOME = "outcome";

    private final Counter loginSuccess;
    private final Counter loginFailure;
    private final Counter registrationSuccess;
    private final Counter registrationConflict;

    public AuthMetrics(MeterRegistry registry) {
        this.loginSuccess = counter(registry, LOGIN, "success", "Login attempts by outcome");
        this.loginFailure = counter(registry, LOGIN, "failure", "Login attempts by outcome");
        this.registrationSuccess = counter(registry, REGISTRATION, "success", "Registrations by outcome");
        this.registrationConflict = counter(registry, REGISTRATION, "conflict", "Registrations by outcome");
    }

    private static Counter counter(MeterRegistry registry, String name, String outcome, String description) {
        return Counter.builder(name).description(description).tag(OUTCOME, outcome).register(registry);
    }

    public void loginSucceeded() {
        loginSuccess.increment();
    }

    public void loginFailed() {
        loginFailure.increment();
    }

    public void registrationSucceeded() {
        registrationSuccess.increment();
    }

    public void registrationConflicted() {
        registrationConflict.increment();
    }
}
