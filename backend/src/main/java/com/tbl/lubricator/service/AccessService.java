package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.domain.Machine;
import com.tbl.lubricator.domain.Role;
import com.tbl.lubricator.repo.MachineRepo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

/** Two questions: which screens may this role open (matrix), and which machines may this person see (jurisdiction). */
@Service
public class AccessService {
    private final MachineRepo machines;
    private final PermissionService perms;

    public AccessService(MachineRepo machines, PermissionService perms) {
        this.machines = machines;
        this.perms = perms;
    }

    public List<String> modules(AppUser u) {
        Set<String> allowed = perms.modules(u.role);
        return PermissionService.MODULES.stream().filter(allowed::contains).toList();
    }

    public boolean hasModule(AppUser u, String module) {
        return perms.modules(u.role).contains(module);
    }

    /** Passes if at least one of the modules is open to the user's role. */
    public void requireModule(AppUser u, String... anyOf) {
        for (String m : anyOf) if (hasModule(u, m)) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This screen is not open to your login type");
    }

    /** Module open AND the role may change records. */
    public void requireWrite(AppUser u, String... anyOf) {
        requireModule(u, anyOf);
        if (!u.role.canWrite) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your login type is read only");
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }

    public boolean canSee(AppUser u, Machine m) {
        if (u.role == Role.ADMIN) return true;
        boolean scoped = has(u.scopeDivision);
        boolean inScope = scoped && u.scopeDivision.equalsIgnoreCase(m.division)
                && (!has(u.scopeSection) || u.scopeSection.equalsIgnoreCase(m.section));
        return switch (u.role) {
            case RAILWAY -> inScope;
            case TECHNICIAN -> (u.id != null && u.id.equals(m.assignedTechnicianId)) || inScope;
            default -> !scoped || inScope;
        };
    }

    public List<Machine> visible(AppUser u) {
        return machines.findAll().stream().filter(m -> canSee(u, m)).toList();
    }

    /** Visible machines narrowed by the Zone / Division / Section filter bar. */
    public List<Machine> visible(AppUser u, String zone, String division, String section) {
        return visible(u).stream()
                .filter(m -> !has(zone) || zone.equalsIgnoreCase(m.zone))
                .filter(m -> !has(division) || division.equalsIgnoreCase(m.division))
                .filter(m -> !has(section) || section.equalsIgnoreCase(m.section))
                .toList();
    }

    public Machine requireVisible(AppUser u, Long id) {
        Machine m = machines.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        if (!canSee(u, m)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found");
        return m;
    }
}
