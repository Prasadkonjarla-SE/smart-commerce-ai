package com.smartcommerce.userservice.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request/response records for /api/users. */
public final class UserDtos {

    private UserDtos() {
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    /** No role field on purpose: self-registration always yields CUSTOMER. */
    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            // BCrypt only uses the first 72 bytes; the service also checks the byte length.
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 150) String fullName,
            @Size(max = 20) @Pattern(regexp = "^[+0-9 ()-]*$", message = "must contain only digits, spaces, +, -, ( or )")
            String phone) {

        /** Trim before validation so pasted addresses with stray spaces are accepted. */
        public RegisterRequest {
            email = trim(email);
        }

        @Override
        public String toString() {
            return "RegisterRequest[email=****, password=****, fullName=****, phone=****]";
        }
    }

    public record LoginRequest(
            @NotBlank @Size(max = 255) String email,
            @NotBlank @Size(max = 72) String password) {

        public LoginRequest {
            email = trim(email);
        }

        @Override
        public String toString() {
            return "LoginRequest[email=****, password=****]";
        }
    }

    public record UserProfile(
            UUID id,
            String email,
            String fullName,
            String phone,
            List<String> roles,
            Instant createdAt) {
    }

    public record AuthResponse(
            String accessToken,
            String tokenType,
            long expiresIn,
            UserProfile user) {

        @Override
        public String toString() {
            return "AuthResponse[accessToken=****, tokenType=" + tokenType + ", expiresIn=" + expiresIn + "]";
        }
    }
}
