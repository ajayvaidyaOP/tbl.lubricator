package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.domain.AuditEntry;
import com.tbl.lubricator.domain.Role;
import com.tbl.lubricator.repo.AuditRepo;
import com.tbl.lubricator.repo.UserRepo;
import com.tbl.lubricator.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

import static com.tbl.lubricator.service.Analytics.map;

/**
 * User Management. Only logins whose role has the "users" module (the Admin by default) can use it,
 * and only an Admin can create or change Admin accounts. New accounts and password resets must be changed at first sign-in.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserRepo users;
    private final AuditRepo auditRepo;
    private final PasswordEncoder encoder;
    private final AccessService access;
    private final SessionService sessions;
    private final AuditService audit;

    public UserController(UserRepo users, AuditRepo auditRepo, PasswordEncoder encoder, AccessService access, SessionService sessions, AuditService audit) {
        this.users = users;
        this.auditRepo = auditRepo;
        this.encoder = encoder;
        this.access = access;
        this.sessions = sessions;
        this.audit = audit;
    }

    /** Other screens (assign technician, work orders) need to pick people, so this list is open to anyone who can write. */
    @GetMapping
    public List<Dto.UserView> list(@AuthenticationPrincipal AppUser actor, @RequestParam(name = "role", required = false) Role role) {
        if (!access.hasModule(actor, "users") && !actor.role.canWrite) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not allowed");
        boolean full = access.hasModule(actor, "users");
        List<AppUser> all = role != null ? users.findByRole(role) : users.findAll();
        return all.stream().filter(u -> full || (u.role == Role.TECHNICIAN && u.active))
                .sorted(Comparator.comparing((AppUser u) -> u.fullName == null ? "" : u.fullName))
                .map(u -> Dto.UserView.of(u, access)).toList();
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(@AuthenticationPrincipal AppUser actor) {
        access.requireModule(actor, "users");
        List<AppUser> all = users.findAll();
        Instant now = Instant.now();
        Map<String, Long> byRole = all.stream().collect(Collectors.groupingBy(u -> u.role.name(), LinkedHashMap::new, Collectors.counting()));
        List<Map<String, Object>> weekly = new ArrayList<>();
        List<AuditEntry> logins = auditRepo.findByActionAndTsAfter("LOGIN", now.minus(35, ChronoUnit.DAYS));
        for (int i = 4; i >= 0; i--) {
            Instant we = now.minus(i * 7L, ChronoUnit.DAYS), ws = we.minus(7, ChronoUnit.DAYS);
            List<AuditEntry> w = logins.stream().filter(e -> !e.ts.isBefore(ws) && e.ts.isBefore(we)).toList();
            weekly.add(map("label", "W" + (5 - i), "logins", w.size(), "activeUsers", w.stream().map(e -> e.actor).distinct().count()));
        }
        List<Map<String, Object>> recent = auditRepo.findTop200ByOrderByTsDesc().stream()
                .filter(e -> e.action != null && (e.action.startsWith("USER_") || e.action.startsWith("PASSWORD") || e.action.equals("LOGIN") || e.action.equals("PERMISSION_CHANGED")))
                .limit(6).map(e -> map("ts", e.ts, "actor", e.actor, "action", e.action, "target", e.target, "ok", e.ok, "detail", e.detail)).toList();
        return map("total", all.size(), "active", all.stream().filter(u -> u.active).count(), "inactive", all.stream().filter(u -> !u.active).count(),
                "roles", byRole.size(), "pendingPasswordChange", all.stream().filter(u -> u.mustChangePassword).count(),
                "passwordCompliant", all.stream().filter(u -> !u.mustChangePassword).count(),
                "inactive30", all.stream().filter(u -> u.active && (u.lastLoginAt == null || u.lastLoginAt.isBefore(now.minus(30, ChronoUnit.DAYS)))).count(),
                "byRole", byRole, "weekly", weekly, "recent", recent);
    }

    @PostMapping
    public Dto.UserView create(@AuthenticationPrincipal AppUser actor, @Valid @RequestBody Dto.UserCreate in, HttpServletRequest req) {
        access.requireModule(actor, "users");
        if (in.role() == Role.ADMIN && actor.role != Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only an Admin can create Admin accounts");
        String username = in.username().trim();
        if (users.existsByUsername(username)) throw new ResponseStatusException(HttpStatus.CONFLICT, "This username is taken");
        PasswordPolicy.violation(in.password(), username).ifPresent(why -> { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, why); });
        AppUser u = new AppUser();
        u.username = username;
        u.passwordHash = encoder.encode(in.password());
        u.passwordChangedAt = Instant.now();
        u.mustChangePassword = true;
        u.fullName = in.fullName().trim();
        u.role = in.role();
        fill(u, in.employeeId(), in.designation(), in.phone(), in.scopeDivision(), in.scopeSection());
        AppUser saved = users.save(u);
        audit.record(actor.username, "USER_CREATED", username, req.getRemoteAddr(), true, "role " + in.role());
        return Dto.UserView.of(saved, access);
    }

    @PutMapping("/{id}")
    public Dto.UserView update(@AuthenticationPrincipal AppUser actor, @PathVariable("id") Long id,
                               @Valid @RequestBody Dto.UserUpdate in, HttpServletRequest req) {
        access.requireModule(actor, "users");
        AppUser u = users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        if (u.role == Role.ADMIN && actor.role != Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only an Admin can change Admin accounts");
        StringBuilder changed = new StringBuilder();
        if (in.fullName() != null && !in.fullName().isBlank()) { u.fullName = in.fullName().trim(); changed.append("name "); }
        if (in.role() != null && in.role() != u.role) {
            if (actor.role != Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only an Admin can change a login type");
            if (u.role == Role.ADMIN && users.countByRoleAndActiveTrue(Role.ADMIN) <= 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one Admin account must stay active");
            }
            u.role = in.role();
            changed.append("role ");
            sessions.revokeAll(u.id);
        }
        if (in.active() != null && in.active() != u.active) {
            if (u.id.equals(actor.id) && !in.active()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot switch off your own account");
            if (!in.active() && u.role == Role.ADMIN && users.countByRoleAndActiveTrue(Role.ADMIN) <= 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one Admin account must stay active");
            }
            u.active = in.active();
            changed.append(in.active() ? "switched-on " : "switched-off ");
            if (!in.active()) sessions.revokeAll(u.id);
        }
        if (in.password() != null && !in.password().isBlank()) {
            PasswordPolicy.violation(in.password(), u.username).ifPresent(why -> { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, why); });
            u.passwordHash = encoder.encode(in.password());
            u.passwordChangedAt = Instant.now();
            u.mustChangePassword = true;
            u.failedLogins = 0;
            u.lockedUntil = null;
            sessions.revokeAll(u.id);
            changed.append("password-reset ");
        }
        fill(u, in.employeeId(), in.designation(), in.phone(), in.scopeDivision(), in.scopeSection());
        AppUser saved = users.save(u);
        audit.record(actor.username, "USER_UPDATED", u.username, req.getRemoteAddr(), true, changed.toString().trim());
        return Dto.UserView.of(saved, access);
    }

    /** Only fields that were sent are changed. Empty text clears a value. */
    private static void fill(AppUser u, String empId, String designation, String phone, String division, String section) {
        if (empId != null) u.employeeId = empId.isBlank() ? null : empId.trim();
        if (designation != null) u.designation = designation.isBlank() ? null : designation.trim();
        if (phone != null) u.phone = phone.isBlank() ? null : phone.trim();
        if (division != null) u.scopeDivision = division.isBlank() ? null : division.trim();
        if (section != null) u.scopeSection = section.isBlank() ? null : section.trim();
    }
}
