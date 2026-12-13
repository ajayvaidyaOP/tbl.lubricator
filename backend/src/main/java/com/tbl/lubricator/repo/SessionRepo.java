package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.AuthSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SessionRepo extends JpaRepository<AuthSession, Long> {
    Optional<AuthSession> findByTokenHash(String tokenHash);
    List<AuthSession> findByUserIdOrderByCreatedAtAsc(Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM AuthSession s WHERE s.userId = :userId")
    int deleteByUserId(@Param("userId") Long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM AuthSession s WHERE s.expiresAt < :t")
    int deleteByExpiresAtBefore(@Param("t") Instant t);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM AuthSession s WHERE s.lastSeenAt < :t")
    int deleteByLastSeenAtBefore(@Param("t") Instant t);
}
