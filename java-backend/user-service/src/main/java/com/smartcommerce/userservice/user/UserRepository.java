package com.smartcommerce.userservice.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<UserAccount, UUID> {

    /** {@code lower(email) = ?} so PostgreSQL can use the ux_users_email_lower index. */
    @Query("select u from UserAccount u where lower(u.email) = lower(:email)")
    Optional<UserAccount> findByEmailNormalized(@Param("email") String email);

    @Query("select count(u) > 0 from UserAccount u where lower(u.email) = lower(:email)")
    boolean existsByEmailNormalized(@Param("email") String email);

    /**
     * Bulk update that does not bump the @Version column, so concurrent logins for the
     * same account cannot fail with an optimistic-lock error.
     */
    @Modifying
    @Query("update UserAccount u set u.lastLoginAt = :at where u.id = :id")
    int updateLastLoginAt(@Param("id") UUID id, @Param("at") Instant at);
}
