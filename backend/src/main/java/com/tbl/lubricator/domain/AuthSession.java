package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** A signed-in browser. Only a SHA-256 hash of the cookie value is stored, so a database leak cannot be used to sign in. */
@Entity
@Table(name = "auth_sessions")
public class AuthSession {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(unique = true, nullable = false, length = 64) public String tokenHash;
    public Long userId;
    public Instant createdAt, lastSeenAt, expiresAt;
    public String ip;
    public String userAgent;
}
