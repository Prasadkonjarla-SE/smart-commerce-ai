package com.smartcommerce.orderservice.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Validation settings for tokens issued by user-service (env: JWT_SECRET, JWT_ISSUER). */
@Validated
@ConfigurationProperties(prefix = "security.jwt")
public record JwtProperties(@NotBlank String secret, @NotBlank String issuer) {

    public static final String DEV_SECRET_MARKER = "dev-only-insecure";
    public static final int MIN_SECRET_BYTES = 32;

    @Override
    public String toString() {
        return "JwtProperties[secret=****, issuer=" + issuer + "]";
    }
}
