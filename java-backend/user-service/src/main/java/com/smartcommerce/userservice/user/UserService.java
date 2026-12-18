package com.smartcommerce.userservice.user;

import com.smartcommerce.userservice.error.EmailAlreadyRegisteredException;
import com.smartcommerce.userservice.error.InvalidRequestException;
import com.smartcommerce.userservice.observability.AuthMetrics;
import com.smartcommerce.userservice.security.JwtTokenService;
import com.smartcommerce.userservice.user.dto.UserDtos.AuthResponse;
import com.smartcommerce.userservice.user.dto.UserDtos.LoginRequest;
import com.smartcommerce.userservice.user.dto.UserDtos.RegisterRequest;
import com.smartcommerce.userservice.user.dto.UserDtos.UserProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    /** Same message for unknown email, wrong password and disabled account: no user enumeration. */
    public static final String INVALID_CREDENTIALS = "Invalid email or password.";
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;
    private final AuthMetrics metrics;
    /** Compared against when the email is unknown, so both paths cost one BCrypt check. */
    private final String timingDummyHash;

    public UserService(UserRepository users, RoleRepository roles, PasswordEncoder passwordEncoder,
                       JwtTokenService tokens, AuthMetrics metrics) {
        this.users = users;
        this.roles = roles;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.metrics = metrics;
        this.timingDummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (passwordBytes(request.password()) > BCRYPT_MAX_BYTES) {
            throw new InvalidRequestException("password must be at most 72 bytes");
        }
        if (users.existsByEmailNormalized(email)) {
            metrics.registrationConflicted();
            throw new EmailAlreadyRegisteredException();
        }

        RoleEntity customer = roles.findByName(Role.CUSTOMER)
                .orElseThrow(() -> new IllegalStateException("Role CUSTOMER is missing; run the Flyway migrations"));

        UserAccount user = new UserAccount(email, passwordEncoder.encode(request.password()),
                request.fullName().trim(), blankToNull(request.phone()));
        user.addRole(customer);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // Lost a race with a concurrent registration for the same email.
            metrics.registrationConflicted();
            throw new EmailAlreadyRegisteredException();
        }

        metrics.registrationSucceeded();
        log.info("Registered user {} with role CUSTOMER", user.getId());
        return authResponse(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        Optional<UserAccount> found = users.findByEmailNormalized(email);

        boolean valid;
        if (found.isEmpty() || passwordBytes(request.password()) > BCRYPT_MAX_BYTES) {
            passwordEncoder.matches(request.password(), timingDummyHash);
            valid = false;
        } else {
            valid = passwordEncoder.matches(request.password(), found.get().getPasswordHash())
                    && found.get().isEnabled();
        }

        if (!valid) {
            metrics.loginFailed();
            log.info("Login failed");
            throw new BadCredentialsException(INVALID_CREDENTIALS);
        }

        UserAccount user = found.get();
        users.updateLastLoginAt(user.getId(), Instant.now());
        metrics.loginSucceeded();
        log.info("User {} logged in", user.getId());
        return authResponse(user);
    }

    @Transactional(readOnly = true)
    public UserProfile currentUser(UUID userId) {
        UserAccount user = users.findById(userId)
                .orElseThrow(() -> new UsernameNotFoundException("Account no longer exists"));
        if (!user.isEnabled()) {
            throw new DisabledException("Account is disabled");
        }
        return toProfile(user);
    }

    private AuthResponse authResponse(UserAccount user) {
        JwtTokenService.IssuedToken token = tokens.issue(user.getId(), user.getEmail(), user.roleNames());
        return new AuthResponse(token.value(), "Bearer", token.expiresInSeconds(), toProfile(user));
    }

    private static UserProfile toProfile(UserAccount user) {
        return new UserProfile(user.getId(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.roleNames(), user.getCreatedAt());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static int passwordBytes(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
