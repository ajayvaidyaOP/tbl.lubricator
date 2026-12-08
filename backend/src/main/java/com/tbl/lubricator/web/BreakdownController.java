package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.BreakdownRepo;
import com.tbl.lubricator.repo.FileRepo;
import com.tbl.lubricator.service.AccessService;
import com.tbl.lubricator.service.Analytics;
import com.tbl.lubricator.service.AuditService;
import com.tbl.lubricator.service.HealthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static com.tbl.lubricator.service.Analytics.map;

/** Uptime & Breakdown: figures, the breakdown list, and raising / closing a fault. */
@RestController
@RequestMapping("/api")
public class BreakdownController {
    private final BreakdownRepo repo;
    private final FileRepo files;
    private final AccessService access;
    private final Analytics analytics;
    private final HealthService health;
    private final AuditService audit;

    public BreakdownController(BreakdownRepo repo, FileRepo files, AccessService access, Analytics analytics, HealthService health, AuditService audit) {
        this.repo = repo;
        this.files = files;
        this.access = access;
        this.analytics = analytics;
        this.health = health;
        this.audit = audit;
    }

    @GetMapping("/uptime/summary")
    public Map<String, Object> summary(@AuthenticationPrincipal AppUser u, @RequestParam(name = "zone", required = false) String zone,
                                       @RequestParam(name = "division", required = false) String division,
                                       @RequestParam(name = "section", required = false) String section,
                                       @RequestParam(name = "from", required = false) String from, @RequestParam(name = "to", required = false) String to) {
        access.requireModule(u, "uptime", "reports");
        List<Machine> ms = access.visible(u, zone, division, section);
        Instant[] p = Analytics.period(from, to, 40);
        Map<String, Object> out = new LinkedHashMap<>(analytics.uptime(ms, p[0], p[1]));
        out.put("points", ms.stream().filter(m -> m.lat != null && m.lng != null).toList());
        return out;
    }

    @GetMapping("/breakdowns")
    public List<Map<String, Object>> list(@AuthenticationPrincipal AppUser u, @RequestParam(name = "openOnly", defaultValue = "false") boolean openOnly) {
        access.requireModule(u, "uptime", "service", "reports");
        Map<Long, Machine> byId = access.visible(u).stream().collect(Collectors.toMap(m -> m.id, m -> m));
        Instant now = Instant.now();
        return repo.findAllByOrderByStartAtDesc().stream().filter(b -> byId.containsKey(b.machineId) && (!openOnly || b.endAt == null)).limit(300)
                .map(b -> map("id", b.id, "machineId", b.machineId, "machineCode", b.machineCode,
                        "location", (byId.get(b.machineId).kmChainage == null ? "" : byId.get(b.machineId).kmChainage),
                        "category", b.category, "description", b.description, "priority", b.priority, "status", b.status, "auto", b.auto,
                        "startAt", b.startAt, "endAt", b.endAt, "raisedBy", b.raisedBy, "resolvedBy", b.resolvedBy, "resolution", b.resolution,
                        "downHrs", Analytics.round1(Duration.between(b.startAt, b.endAt != null ? b.endAt : now).toMinutes() / 60.0))).toList();
    }

    /** Technician / Maintenance raise a fault that the system did not detect (the "Raise Breakdown / Fault" screen). */
    @PostMapping("/breakdowns")
    public Breakdown raise(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.BreakdownIn in, HttpServletRequest req) {
        access.requireWrite(u, "uptime");
        Machine m = access.requireVisible(u, in.machineId());
        Instant now = Instant.now();
        Breakdown b = new Breakdown();
        b.machineId = m.id;
        b.machineCode = m.machineCode;
        b.category = in.category().trim();
        b.description = in.description().trim();
        b.priority = in.priority() == null ? Priority.MEDIUM : in.priority();
        b.startAt = in.startAt() != null && !in.startAt().isAfter(now) ? in.startAt() : now;
        b.auto = false;
        b.status = "OPEN";
        b.raisedBy = u.fullName;
        final Breakdown saved = repo.save(b);
        if (in.fileIds() != null) {
            for (Long fid : in.fileIds()) {
                files.findById(fid).filter(f -> f.refType == null && u.fullName.equals(f.uploadedBy)).ifPresent(f -> {
                    f.refType = "BREAKDOWN";
                    f.refId = saved.id;
                    f.machineId = m.id;
                    files.save(f);
                });
            }
        }
        audit.record(u.username, "BREAKDOWN_RAISED", m.machineCode, req.getRemoteAddr(), true, saved.category);
        return saved;
    }

    @PutMapping("/breakdowns/{id}/progress")
    public Breakdown progress(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id) {
        access.requireWrite(u, "uptime", "service");
        Breakdown b = find(u, id);
        if (b.endAt != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Already resolved");
        b.status = "IN_PROGRESS";
        return repo.save(b);
    }

    @PutMapping("/breakdowns/{id}/resolve")
    public Breakdown resolve(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, @Valid @RequestBody Dto.ResolveIn in, HttpServletRequest req) {
        access.requireWrite(u, "uptime", "service");
        Breakdown b = find(u, id);
        if (b.endAt != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Already resolved");
        b.endAt = Instant.now();
        b.status = "RESOLVED";
        b.resolvedBy = u.fullName;
        b.resolution = in.resolution();
        repo.save(b);
        health.refresh(b.machineId);
        audit.record(u.username, "BREAKDOWN_RESOLVED", b.machineCode, req.getRemoteAddr(), true, null);
        return b;
    }

    private Breakdown find(AppUser u, Long id) {
        Breakdown b = repo.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Breakdown not found"));
        access.requireVisible(u, b.machineId);
        return b;
    }
}
