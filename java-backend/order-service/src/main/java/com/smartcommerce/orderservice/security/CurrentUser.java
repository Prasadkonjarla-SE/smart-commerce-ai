package com.smartcommerce.orderservice.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.UUID;

/** The caller, as described by the validated JWT in the SecurityContext. */
public record CurrentUser(UUID id, List<String> roles) {

    public static final String CLAIM_USER_ID = "userId";
    public static final String CLAIM_ROLES = "roles";

    public static final String CUSTOMER = "CUSTOMER";
    public static final String SUPPORT_AGENT = "SUPPORT_AGENT";
    public static final String ADMIN = "ADMIN";

    public static CurrentUser from(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList(CLAIM_ROLES);
        return new CurrentUser(UUID.fromString(jwt.getClaimAsString(CLAIM_USER_ID)),
                roles == null ? List.of() : List.copyOf(roles));
    }

    /** SUPPORT_AGENT and ADMIN may see every order and decide incidents. */
    public boolean isStaff() {
        return roles.contains(SUPPORT_AGENT) || roles.contains(ADMIN);
    }

    /** Role recorded in approval_audit: ADMIN wins if the user has both. */
    public String approvalRole() {
        if (roles.contains(ADMIN)) {
            return ADMIN;
        }
        if (roles.contains(SUPPORT_AGENT)) {
            return SUPPORT_AGENT;
        }
        throw new IllegalStateException("Caller has no approval role");
    }
}
