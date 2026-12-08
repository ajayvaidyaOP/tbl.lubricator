package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.domain.Role;
import com.tbl.lubricator.domain.RolePermission;
import com.tbl.lubricator.service.AccessService;
import com.tbl.lubricator.service.AuditService;
import com.tbl.lubricator.service.PermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Access Rights Matrix (role x module). Anyone with User Management can read it; only an Admin can change it. */
@RestController
@RequestMapping("/api/permissions")
public class PermissionController {
    private final PermissionService perms;
    private final AccessService access;
    private final AuditService audit;

    public PermissionController(PermissionService perms, AccessService access, AuditService audit) {
        this.perms = perms;
        this.access = access;
        this.audit = audit;
    }

    @GetMapping
    public Map<String, Object> matrix(@AuthenticationPrincipal AppUser u) {
        access.requireModule(u, "users");
        Map<String, Map<String, Boolean>> m = new LinkedHashMap<>();
        for (Role r : Role.values()) {
            Map<String, Boolean> row = new LinkedHashMap<>();
            for (String mod : PermissionService.MODULES) row.put(mod, false);
            m.put(r.name(), row);
        }
        List<RolePermission> all = perms.matrix();
        for (RolePermission p : all) if (m.containsKey(p.role.name())) m.get(p.role.name()).put(p.module, p.allowed);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("modules", PermissionService.MODULES);
        out.put("roles", List.of(Role.values()));
        out.put("matrix", m);
        return out;
    }

    @PutMapping
    public Map<String, String> change(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.PermIn in, HttpServletRequest req) {
        if (u.role != Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the Admin can change access rights");
        perms.set(in.role(), in.module(), in.allowed());
        audit.record(u.username, "PERMISSION_CHANGED", in.role() + ":" + in.module(), req.getRemoteAddr(), true, in.allowed() ? "allowed" : "removed");
        return Map.of("status", "ok");
    }
}
