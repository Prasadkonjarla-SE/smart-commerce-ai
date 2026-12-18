package com.smartcommerce.userservice.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Maps the {@code roles} reference table (rows are seeded by V2; never created by the app). */
@Entity
@Table(name = "roles")
public class RoleEntity {

    @Id
    @Column(name = "id", nullable = false)
    private Short id;

    @Enumerated(EnumType.STRING)
    @Column(name = "name", nullable = false, unique = true, length = 32)
    private Role name;

    @Column(name = "description")
    private String description;

    protected RoleEntity() {
    }

    public Short getId() {
        return id;
    }

    public Role getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }
}
