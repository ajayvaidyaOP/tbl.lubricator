package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.Role;
import com.tbl.lubricator.domain.RolePermission;
import com.tbl.lubricator.repo.PermRepo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/** Access Rights Matrix (role x module). Defaults follow the design; the Admin can change them in User Management. */
@Service
public class PermissionService {
    public static final List<String> MODULES = List.of(
            "dashboard", "live", "service", "uptime", "cof", "reports", "alerts", "assets", "users", "install", "settings");

    /** module -> letters of the roles that may open it: A Admin, O Operations, M Maintenance, S Supervisor, T Technician, R Railway, V Viewer */
    private static final Map<String, String> DEFAULTS = Map.ofEntries(
            Map.entry("dashboard", "AOMSTRV"), Map.entry("live", "AOMSTV"), Map.entry("service", "AOMR"),
            Map.entry("uptime", "AOMTR"), Map.entry("cof", "AOMTR"), Map.entry("reports", "AOMSTR"),
            Map.entry("alerts", "AOMSTR"), Map.entry("assets", "AO"), Map.entry("users", "A"),
            Map.entry("install", "AOMT"), Map.entry("settings", "A"));
    private static final String LETTERS = "AOMSTRV";

    private final PermRepo repo;
    private volatile Map<Role, Set<String>> cache;

    public PermissionService(PermRepo repo) {
        this.repo = repo;
    }

    private Map<Role, Set<String>> load() {
        Map<Role, Set<String>> c = cache;
        if (c != null) return c;
        synchronized (this) {
            if (repo.count() == 0) {
                Role[] roles = Role.values();
                for (String module : MODULES) {
                    for (int i = 0; i < roles.length; i++) {
                        RolePermission p = new RolePermission();
                        p.role = roles[i];
                        p.module = module;
                        p.allowed = DEFAULTS.get(module).indexOf(LETTERS.charAt(i)) >= 0;
                        repo.save(p);
                    }
                }
            }
            Map<Role, Set<String>> m = new EnumMap<>(Role.class);
            for (RolePermission p : repo.findAll()) {
                if (p.allowed) m.computeIfAbsent(p.role, k -> new HashSet<>()).add(p.module);
            }
            cache = m;
            return m;
        }
    }

    public Set<String> modules(Role r) {
        return load().getOrDefault(r, Set.of());
    }

    public List<RolePermission> matrix() {
        load();
        return repo.findAll();
    }

    public synchronized void set(Role role, String module, boolean allowed) {
        if (!MODULES.contains(module)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown module");
        if (role == Role.ADMIN && (module.equals("users") || module.equals("settings")) && !allowed) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The Admin must keep User Management and Settings");
        }
        load();
        RolePermission p = repo.findByRoleAndModule(role, module).orElseGet(RolePermission::new);
        p.role = role;
        p.module = module;
        p.allowed = allowed;
        repo.save(p);
        cache = null;
    }
}
