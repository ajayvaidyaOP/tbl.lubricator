package com.tbl.lubricator.service;

import com.tbl.lubricator.config.AppProperties;
import com.tbl.lubricator.config.Hashing;
import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.domain.AuthSession;
import com.tbl.lubricator.repo.SessionRepo;
import com.tbl.lubricator.repo.UserRepo;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * Server-side sessions. The browser holds a random 256-bit value in an HttpOnly cookie; the database holds only its hash.
 * A session can be ended at any time (sign out, password change, account switched off) and has an idle and an absolute limit.
 */
@Service
public class SessionService {
    private static final int MAX_SESSIONS_PER_USER = 5;

    private final SessionRepo sessions;
    private final UserRepo users;
    private final AppProperties props;
    private final SecureRandom random = new SecureRandom();

    public SessionService(SessionRepo sessions, UserRepo users, AppProperties props) {
        this.sessions = sessions;
        this.users = users;
        this.props = props;
    }

    /** Returns the raw cookie value. It is never stored. */
    public String create(AppUser u, String ip, String userAgent) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = Instant.now();
        AuthSession s = new AuthSession();
        s.tokenHash = Hashing.sha256Hex(raw);
        s.userId = u.id;
        s.createdAt = now;
        s.lastSeenAt = now;
        s.expiresAt = now.plus(props.security().absoluteMinutes(), ChronoUnit.MINUTES);
        s.ip = cut(ip, 64);
        s.userAgent = cut(userAgent, 200);
        sessions.save(s);
        List<AuthSession> all = sessions.findByUserIdOrderByCreatedAtAsc(u.id);
        for (int i = 0; i < all.size() - MAX_SESSIONS_PER_USER; i++) sessions.delete(all.get(i));
        return raw;
    }

    @Transactional
    public Optional<AppUser> resolve(String raw) {
        if (raw == null || raw.length() < 20 || raw.length() > 100) return Optional.empty();
        AuthSession s = sessions.findByTokenHash(Hashing.sha256Hex(raw)).orElse(null);
        if (s == null) return Optional.empty();
        Instant now = Instant.now();
        boolean expired = s.expiresAt.isBefore(now)
                || s.lastSeenAt.plus(props.security().idleMinutes(), ChronoUnit.MINUTES).isBefore(now);
        if (expired) {
            sessions.delete(s);
            return Optional.empty();
        }
        Optional<AppUser> user = users.findById(s.userId).filter(u -> u.active);
        if (user.isEmpty()) {
            sessions.delete(s);
            return Optional.empty();
        }
        if (s.lastSeenAt.plusSeconds(60).isBefore(now)) {
            s.lastSeenAt = now;
            sessions.save(s);
        }
        return user;
    }

    @Transactional
    public void revoke(String raw) {
        if (raw == null) return;
        sessions.findByTokenHash(Hashing.sha256Hex(raw)).ifPresent(sessions::delete);
    }

    @Transactional
    public void revokeAll(Long userId) {
        sessions.deleteByUserId(userId);
    }

    /** Ends every session of the user except the one in use (after a password change). */
    @Transactional
    public void revokeOthers(Long userId, String keepRaw) {
        String keep = keepRaw == null ? "" : Hashing.sha256Hex(keepRaw);
        for (AuthSession s : sessions.findByUserIdOrderByCreatedAtAsc(userId)) {
            if (!s.tokenHash.equals(keep)) sessions.delete(s);
        }
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 60_000)
    @Transactional
    public void cleanup() {
        Instant now = Instant.now();
        sessions.deleteByExpiresAtBefore(now);
        sessions.deleteByLastSeenAtBefore(now.minus(props.security().idleMinutes(), ChronoUnit.MINUTES));
    }

    private static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }
}
