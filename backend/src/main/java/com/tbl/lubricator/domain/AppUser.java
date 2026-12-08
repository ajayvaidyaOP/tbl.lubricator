package com.tbl.lubricator.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "app_users")
public class AppUser {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(unique = true, nullable = false) public String username;
    @JsonIgnore public String passwordHash;
    public String fullName;
    @Enumerated(EnumType.STRING) public Role role;
    public boolean active = true;

    public String employeeId, designation, phone;
    public Instant lastLoginAt;

    /** True until the person has chosen their own password (new accounts, Admin resets, first Admin). */
    public boolean mustChangePassword = false;
    public Instant passwordChangedAt;

    /** Brute-force protection. */
    public int failedLogins = 0;
    public Instant lockedUntil;

    /** Railway officers (DEN / ADEN / SSE): they see only the machines of this division (and section). Set by the Admin. */
    public String scopeDivision;
    public String scopeSection;
}
