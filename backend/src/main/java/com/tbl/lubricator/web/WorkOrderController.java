package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.*;
import com.tbl.lubricator.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

import static com.tbl.lubricator.service.Analytics.map;

/** Service & Maintenance: work orders, the schedule, spare parts and the dashboard figures. */
@RestController
@RequestMapping("/api")
public class WorkOrderController {
    public static final Set<String> TYPES = Set.of("PM", "LUBRICANT_REFILL", "BATTERY_CHECK", "SOLAR_CHECK", "PUMP_SERVICE",
            "PLC_IOT_CHECK", "GENERAL_INSPECTION", "CORRECTIVE", "COF_VERIFICATION");
    private static final Set<String> STATUSES = Set.of("OPEN", "IN_PROGRESS", "COMPLETED", "CANCELLED");

    private final WorkOrderRepo orders;
    private final SparePartRepo spares;
    private final MachineRepo machines;
    private final UserRepo users;
    private final ServiceRepo services;
    private final AccessService access;
    private final Analytics analytics;
    private final HealthService health;
    private final AuditService audit;

    public WorkOrderController(WorkOrderRepo orders, SparePartRepo spares, MachineRepo machines, UserRepo users, ServiceRepo services,
                               AccessService access, Analytics analytics, HealthService health, AuditService audit) {
        this.orders = orders;
        this.spares = spares;
        this.machines = machines;
        this.users = users;
        this.services = services;
        this.access = access;
        this.analytics = analytics;
        this.health = health;
        this.audit = audit;
    }

    @GetMapping("/service/summary")
    public Map<String, Object> summary(@AuthenticationPrincipal AppUser u, @RequestParam(name = "zone", required = false) String zone,
                                       @RequestParam(name = "division", required = false) String division,
                                       @RequestParam(name = "section", required = false) String section,
                                       @RequestParam(name = "from", required = false) String from, @RequestParam(name = "to", required = false) String to) {
        access.requireModule(u, "service", "reports");
        List<Machine> ms = access.visible(u, zone, division, section);
        Map<Long, Machine> byId = ms.stream().collect(Collectors.toMap(m -> m.id, m -> m));
        Instant[] p = Analytics.period(from, to, 30);
        Instant now = Instant.now();
        LocalDate today = LocalDate.now(Analytics.IST);
        Map<String, Object> up = analytics.uptime(ms, p[0], p[1]);
        List<WorkOrder> wos = orders.findAllByOrderByCreatedAtDesc().stream().filter(w -> byId.containsKey(w.machineId)).toList();
        List<WorkOrder> open = wos.stream().filter(w -> w.status.equals("OPEN") || w.status.equals("IN_PROGRESS")).toList();

        Map<String, Long> schedule = open.stream().filter(w -> w.dueDate != null && !w.dueDate.isBefore(today) && !w.dueDate.isAfter(today.plusDays(30)))
                .collect(Collectors.groupingBy(w -> w.type, LinkedHashMap::new, Collectors.counting()));
        List<Map<String, Object>> scheduleRows = new ArrayList<>();
        schedule.forEach((k, v) -> scheduleRows.add(map("type", k, "count", v)));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> monthlyBd = (List<Map<String, Object>>) up.get("monthly");
        List<Map<String, Object>> trend = new ArrayList<>();
        YearMonth cur = YearMonth.now(Analytics.IST);
        for (int k = 6; k >= 0; k--) {
            YearMonth ym = cur.minusMonths(k);
            Instant a = ym.atDay(1).atStartOfDay(Analytics.IST).toInstant();
            Instant z = ym.plusMonths(1).atDay(1).atStartOfDay(Analytics.IST).toInstant();
            long pm = wos.stream().filter(w -> "COMPLETED".equals(w.status) && w.completedAt != null && !w.completedAt.isBefore(a) && w.completedAt.isBefore(z)
                    && !w.type.equals("CORRECTIVE")).count();
            long corr = wos.stream().filter(w -> "COMPLETED".equals(w.status) && w.completedAt != null && !w.completedAt.isBefore(a) && w.completedAt.isBefore(z)
                    && w.type.equals("CORRECTIVE")).count();
            Map<String, Object> bd = monthlyBd.get(6 - k);
            double down = ((Number) bd.get("downtimeHrs")).doubleValue();
            double tot = ms.size() * ym.lengthOfMonth() * 24.0;
            trend.add(map("label", ym.format(DateTimeFormatter.ofPattern("MMM-yy")), "pm", pm, "corrective", corr, "breakdown", bd.get("breakdowns"),
                    "uptimePct", Analytics.round1(tot <= 0 ? 100 : Math.max(0, 100 * (1 - down / tot)))));
        }

        List<Map<String, Object>> openRows = open.stream()
                .sorted(Comparator.comparing((WorkOrder w) -> w.priority.ordinal()).thenComparing(w -> w.createdAt))
                .limit(8).map(w -> row(w, byId.get(w.machineId), now)).toList();
        List<Map<String, Object>> upcoming = open.stream().filter(w -> w.dueDate != null && !w.dueDate.isBefore(today) && !w.dueDate.isAfter(today.plusDays(7)))
                .sorted(Comparator.comparing((WorkOrder w) -> w.dueDate)).limit(6).map(w -> row(w, byId.get(w.machineId), now)).toList();

        Map<String, List<Machine>> groups = new LinkedHashMap<>();
        for (Machine m : ms) groups.computeIfAbsent((m.zone == null ? "" : m.zone) + "|" + (m.division == null ? "" : m.division), k -> new ArrayList<>()).add(m);
        List<Map<String, Object>> byDivision = new ArrayList<>();
        groups.forEach((k, list) -> {
            String[] zd = k.split("\\|", -1);
            byDivision.add(map("zone", zd[0], "division", zd[1], "total", list.size(),
                    "inService", list.stream().filter(m -> m.status == Status.GREEN || m.status == Status.YELLOW || m.status == Status.PENDING).count(),
                    "underMaintenance", list.stream().filter(m -> m.status == Status.UNDER_SERVICE).count(),
                    "breakdown", list.stream().filter(m -> m.status == Status.RED).count(),
                    "serviceDue", list.stream().filter(m -> health.serviceDue(m, now)).count()));
        });
        return map("fleet", analytics.fleet(ms), "uptime", up, "schedule", scheduleRows, "trend", trend, "openOrders", openRows,
                "openCount", open.size(), "upcoming", upcoming, "byDivision", byDivision, "assets", ms);
    }

    private static Map<String, Object> row(WorkOrder w, Machine m, Instant now) {
        return map("id", w.id, "woNo", w.woNo, "machineId", w.machineId, "machineCode", w.machineCode,
                "location", m == null ? "" : (m.kmChainage == null ? "" : m.kmChainage) + (m.curveNo == null ? "" : " (" + m.curveNo + ")"),
                "type", w.type, "issue", w.issue, "priority", w.priority, "status", w.status, "dueDate", w.dueDate,
                "ageDays", ChronoUnit.DAYS.between(w.createdAt, now), "assignedToName", w.assignedToName);
    }

    @GetMapping("/workorders")
    public List<Map<String, Object>> list(@AuthenticationPrincipal AppUser u, @RequestParam(name = "status", required = false) String status,
                                           @RequestParam(name = "machineId", required = false) Long machineId) {
        access.requireModule(u, "service", "reports");
        Map<Long, Machine> byId = access.visible(u).stream().collect(Collectors.toMap(m -> m.id, m -> m));
        Instant now = Instant.now();
        return orders.findAllByOrderByCreatedAtDesc().stream().filter(w -> byId.containsKey(w.machineId))
                .filter(w -> status == null || status.isBlank() || status.equalsIgnoreCase(w.status))
                .filter(w -> machineId == null || machineId.equals(w.machineId)).limit(300)
                .map(w -> row(w, byId.get(w.machineId), now)).toList();
    }

    @PostMapping("/workorders")
    public WorkOrder create(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.WorkOrderIn in, HttpServletRequest req) {
        access.requireWrite(u, "service");
        Machine m = access.requireVisible(u, in.machineId());
        String type = in.type().trim().toUpperCase();
        if (!TYPES.contains(type)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown work order type");
        WorkOrder w = new WorkOrder();
        w.woNo = String.format("WO-%04d", orders.count() + 1);
        w.machineId = m.id;
        w.machineCode = m.machineCode;
        w.type = type;
        w.issue = in.issue().trim();
        w.priority = in.priority() == null ? Priority.MEDIUM : in.priority();
        w.status = "OPEN";
        w.dueDate = in.dueDate();
        w.createdAt = Instant.now();
        w.createdBy = u.fullName;
        if (in.assignedToId() != null) {
            AppUser a = users.findById(in.assignedToId()).filter(x -> x.active && x.role.canWrite)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an active technician or engineer"));
            w.assignedToId = a.id;
            w.assignedToName = a.fullName;
        }
        WorkOrder saved = orders.save(w);
        audit.record(u.username, "WORK_ORDER_CREATED", saved.woNo, req.getRemoteAddr(), true, m.machineCode + " " + type);
        return saved;
    }

    @PutMapping("/workorders/{id}")
    public WorkOrder update(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, @Valid @RequestBody Dto.WorkOrderUpdate in, HttpServletRequest req) {
        access.requireWrite(u, "service");
        WorkOrder w = orders.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Work order not found"));
        Machine m = access.requireVisible(u, w.machineId);
        if (in.notes() != null) w.notes = in.notes();
        if (in.partsUsed() != null) w.partsUsed = in.partsUsed();
        if (in.assignedToId() != null) {
            AppUser a = users.findById(in.assignedToId()).filter(x -> x.active && x.role.canWrite)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an active technician or engineer"));
            w.assignedToId = a.id;
            w.assignedToName = a.fullName;
        }
        if (in.status() != null && !in.status().equalsIgnoreCase(w.status)) {
            String s = in.status().trim().toUpperCase();
            if (!STATUSES.contains(s)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown status");
            if (w.status.equals("COMPLETED") || w.status.equals("CANCELLED")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This work order is closed");
            Instant now = Instant.now();
            w.status = s;
            if (s.equals("IN_PROGRESS")) {
                w.startedAt = now;
                m.underService = true;
            } else if (s.equals("COMPLETED") || s.equals("CANCELLED")) {
                final Long thisId = w.id;
                boolean other = orders.findByMachineIdAndStatus(m.id, "IN_PROGRESS").stream().anyMatch(x -> !x.id.equals(thisId));
                if (!other) m.underService = false;
                if (s.equals("COMPLETED")) {
                    w.completedAt = now;
                    m.lastServiceAt = now;
                    ServiceRecord r = new ServiceRecord();
                    r.machineId = m.id;
                    r.machineCode = m.machineCode;
                    r.kind = "SERVICE";
                    r.notes = w.woNo + " (" + w.type + "): " + (w.notes == null ? w.issue : w.notes);
                    r.partsReplaced = w.partsUsed;
                    r.byUserId = u.id;
                    r.byName = u.fullName;
                    r.createdAt = now;
                    services.save(r);
                }
            }
            machines.save(m);
            health.refresh(m.id);
        }
        audit.record(u.username, "WORK_ORDER_UPDATED", w.woNo, req.getRemoteAddr(), true, w.status);
        return orders.save(w);
    }

    /* ---- spare parts ---- */
    @GetMapping("/spares")
    public List<SparePart> spares(@AuthenticationPrincipal AppUser u) {
        access.requireModule(u, "service");
        return spares.findAllByOrderByNameAsc();
    }

    @PostMapping("/spares")
    public SparePart addSpare(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.SpareIn in, HttpServletRequest req) {
        access.requireWrite(u, "service");
        SparePart s = new SparePart();
        s.partNo = in.partNo().trim();
        s.name = in.name().trim();
        s.unit = in.unit() == null || in.unit().isBlank() ? "pcs" : in.unit().trim();
        s.qty = in.qty() == null ? 0 : in.qty();
        s.minQty = in.minQty() == null ? 0 : in.minQty();
        s.location = in.location();
        try {
            s = spares.save(s);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This part number already exists");
        }
        audit.record(u.username, "SPARE_ADDED", s.partNo, req.getRemoteAddr(), true, null);
        return s;
    }

    @PutMapping("/spares/{id}/adjust")
    public SparePart adjust(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, @Valid @RequestBody Dto.AdjustIn in, HttpServletRequest req) {
        access.requireWrite(u, "service");
        SparePart s = spares.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Part not found"));
        int q = s.qty + in.delta();
        if (q < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stock cannot go below zero");
        s.qty = q;
        audit.record(u.username, "SPARE_ADJUSTED", s.partNo, req.getRemoteAddr(), true, (in.delta() > 0 ? "+" : "") + in.delta());
        return spares.save(s);
    }
}
