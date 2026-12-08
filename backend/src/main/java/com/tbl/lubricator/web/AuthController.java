package com.tbl.lubricator.web;

import com.tbl.lubricator.config.AppProperties;
import com.tbl.lubricator.config.Cookies;
import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.repo.UserRepo;
import com.tbl.lubricator.service.AccessService;
import com.tbl.lubricator.service.AuditService;
import com.tbl.lubricator.service.PasswordPolicy;
import com.tbl.lubricator.service.SessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserRepo users;
    private final PasswordEncoder encoder;
    private final SessionService sessions;
    private final AccessService access;
    private final AuditService audit;
    private final AppProperties props;
    /** Compared when the username does not exist, so a missing user takes as long as a wrong password. */
    private final String dummyHash;

    public AuthController(UserRepo users, PasswordEncoder encoder, SessionService sessions, AccessService access,
                          AuditService audit, AppProperties props) {
        this.users = users;
        this.encoder = encoder;
        this.sessions = sessions;
        this.access = access;
        this.audit = audit;
        this.props = props;
        this.dummyHash = encoder.encode("unused-" + UUID.randomUUID());
    }

    /** The web app calls this once before signing in so the CSRF cookie exists. */
    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf() {
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/login")
    public Dto.UserView login(@Valid @RequestBody Dto.LoginIn in, HttpServletRequest req, HttpServletResponse res) {
        var sec = props.security();
        String ip = req.getRemoteAddr();
        String username = in.username().trim();
        Instant now = Instant.now();

        AppUser u = users.findByUsername(username).orElse(null);
        boolean passwordOk = encoder.matches(in.password(), u != null ? u.passwordHash : dummyHash);
        boolean locked = u != null && u.lockedUntil != null && u.lockedUntil.isAfter(now);

        if (u == null || !u.active || locked || !passwordOk) {
            if (u != null && !locked) {
                u.failedLogins++;
                if (u.failedLogins >= sec.maxFailedLogins()) {
                    u.lockedUntil = now.plus(sec.lockMinutes(), ChronoUnit.MINUTES);
                    u.failedLogins = 0;
                    audit.record(username, "ACCOUNT_LOCKED", username, ip, false, "too many wrong passwords");
                }
                users.save(u);
            }
            audit.record(username, "LOGIN_FAILED", null, ip, false, locked ? "account is locked" : null);
            // one message for every failure: do not reveal which usernames exist
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong username or password, or the account is temporarily locked");
        }

        u.failedLogins = 0;
        u.lockedUntil = null;
        u.lastLoginAt = now;
        users.save(u);
        String raw = sessions.create(u, ip, req.getHeader("User-Agent"));
        res.addHeader(Cookies.SET_COOKIE, Cookies.session(sec, raw, false));
        audit.record(u.username, "LOGIN", null, ip, true, null);
        return Dto.UserView.of(u, access);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AppUser u, HttpServletRequest req, HttpServletResponse res) {
        var sec = props.security();
        sessions.revoke(Cookies.read(req, sec.cookieName()));
        res.addHeader(Cookies.SET_COOKIE, Cookies.session(sec, "", true));
        if (u != null) audit.record(u.username, "LOGOUT", null, req.getRemoteAddr(), true, null);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public Dto.UserView me(@AuthenticationPrincipal AppUser u) {
        return Dto.UserView.of(u, access);
    }

    @PostMapping("/change-password")
    public Dto.UserView changePassword(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.ChangePasswordIn in,
                                       HttpServletRequest req) {
        String ip = req.getRemoteAddr();
        if (!encoder.matches(in.currentPassword(), u.passwordHash)) {
            audit.record(u.username, "PASSWORD_CHANGE_FAILED", null, ip, false, "wrong current password");
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The current password is wrong");
        }
        PasswordPolicy.violation(in.newPassword(), u.username).ifPresent(why -> {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
        });
        if (encoder.matches(in.newPassword(), u.passwordHash)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The new password must be different from the current one");
        }
        u.passwordHash = encoder.encode(in.newPassword());
        u.mustChangePassword = false;
        u.passwordChangedAt = Instant.now();
        users.save(u);
        sessions.revokeOthers(u.id, Cookies.read(req, props.security().cookieName()));   // sign out every other device
        audit.record(u.username, "PASSWORD_CHANGED", null, ip, true, null);
        return Dto.UserView.of(u, access);
    }
}
