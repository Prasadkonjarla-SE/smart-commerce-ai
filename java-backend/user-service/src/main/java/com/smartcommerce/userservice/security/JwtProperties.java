package com.smartcommerce.userservice.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * JWT settings, bound from {@code security.jwt.*} (env: JWT_SECRET, JWT_EXPIRATION_MS, JWT_ISSUER).
 */
@Validated
@ConfigurationProperties(prefix = "security.jwt")
public record JwtProperties(
        @NotBlank String secret,
        @Positive long expirationMs,
        @NotBlank String issuer) {

    /** Marker in the built-in development secret; its presence triggers a startup warning. */
    public static final String DEV_SECRET_MARKER = "dev-only-insecure";

    /** HS256 requires a key of at least 256 bits. */
    public static final int MIN_SECRET_BYTES = 32;

    @Override
    public String toString() {
        // Never expose the secret through logs or actuator output.
        return "JwtProperties[secret=****, expirationMs=" + expirationMs + ", issuer=" + issuer + "]";
    }
}
