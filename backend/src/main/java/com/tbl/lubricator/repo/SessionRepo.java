package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.AuthSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SessionRepo extends JpaRepository<AuthSession, Long> {
    Optional<AuthSession> findByTokenHash(String tokenHash);
    List<AuthSession> findByUserIdOrderByCreatedAtAsc(Long userId);
    long deleteByUserId(Long userId);
    long deleteByExpiresAtBefore(Instant t);
    long deleteByLastSeenAtBefore(Instant t);
}
