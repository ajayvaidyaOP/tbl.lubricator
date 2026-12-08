package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.*;
import com.tbl.lubricator.service.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import static com.tbl.lubricator.service.Analytics.map;

/** Reports & Analytics: the KPI dashboard and the report generator (rows are exported or printed by the web app). */
@RestController
@RequestMapping("/api/reports")
public class ReportController {
    private final AccessService access;
    private final Analytics analytics;
    private final CofRepo cofRepo;
    private final WorkOrderRepo orders;
    private final BreakdownRepo breakdowns;
    private final ReportRunRepo runs;
    private final SettingsService settings;
    private final AuditService audit;

    public ReportController(AccessService access, Analytics analytics, CofRepo cofRepo, WorkOrderRepo orders, BreakdownRepo breakdowns,
                            ReportRunRepo runs, SettingsService settings, AuditService audit) {
        this.access = access;
        this.analytics = analytics;
        this.cofRepo = cofRepo;
        this.orders = orders;
        this.breakdowns = breakdowns;
        this.runs = runs;
        this.settings = settings;
        this.audit = audit;
    }

    @GetMapping("/analytics")
    public Map<String, Object> analytics(@AuthenticationPrincipal AppUser u, @RequestParam(name = "zone", required = false) String zone,
                                         @RequestParam(name = "division", required = false) String division,
                                         @RequestParam(name = "section", required = false) String section,
                                         @RequestParam(name = "from", required = false) String from, @RequestParam(name = "to", required = false) String to) {
        access.requireModule(u, "reports");
        List<Machine> ms = access.visible(u, zone, division, section);
        Set<Long> ids = ms.stream().map(m -> m.id).collect(Collectors.toSet());
        Instant[] p = Analytics.period(from, to, 30);
        LocalDate today = LocalDate.now(Analytics.IST);
        Map<String, Object> up = analytics.uptime(ms, p[0], p[1]);

        List<CofInspection> cofs = cofRepo.findAllByOrderByInspectionAtDesc().stream()
                .filter(c -> ids.contains(c.machineId) && !c.inspectionAt.isBefore(p[0]) && c.inspectionAt.isBefore(p[1])).toList();
        long compliant = cofs.stream().filter(c -> "COMPLIANT".equals(c.result)).count();
        double avgAfter = cofs.stream().filter(c -> c.cofAfter != null).mapToDouble(c -> c.cofAfter).average().orElse(0);

        List<WorkOrder> pmOrders = orders.findAll().stream().filter(w -> ids.contains(w.machineId) && !w.type.equals("CORRECTIVE")).toList();
        long pmDone = pmOrders.stream().filter(w -> "COMPLETED".equals(w.status) && w.completedAt != null && !w.completedAt.isBefore(p[0]) && w.completedAt.isBefore(p[1])).count();
        long pmOverdue = pmOrders.stream().filter(w -> (w.status.equals("OPEN") || w.status.equals("IN_PROGRESS")) && w.dueDate != null && w.dueDate.isBefore(today)).count();
        long pmDue = pmOrders.stream().filter(w -> (w.status.equals("OPEN") || w.status.equals("IN_PROGRESS")) && (w.dueDate == null || !w.dueDate.isBefore(today))).count();
        double pmPct = pmDone + pmDue + pmOverdue == 0 ? 100 : Analytics.round1(100.0 * pmDone / (pmDone + pmDue + pmOverdue));

        double uptime = ((Number) up.get("uptimePct")).doubleValue();
        double mtbf = ((Number) up.get("mtbf")).doubleValue();
        double mttr = ((Number) up.get("mttr")).doubleValue();
        double cofLimit = settings.dbl("cof.compliantMax");
        List<Map<String, Object>> kpis = List.of(
                map("name", "System Uptime", "target", "\u2265 " + settings.get("uptime.targetPct") + " %", "actual", uptime + " %", "ok", uptime >= settings.dbl("uptime.targetPct")),
                map("name", "MTBF", "target", "\u2265 1,000 hrs", "actual", Math.round(mtbf) + " hrs", "ok", mtbf >= 1000),
                map("name", "MTTR", "target", "\u2264 8.0 hrs", "actual", mttr + " hrs", "ok", mttr <= 8.0),
                map("name", "PM Compliance", "target", "\u2265 90 %", "actual", pmPct + " %", "ok", pmPct >= 90),
                map("name", "Avg. CoF (gauge face)", "target", "\u2264 " + cofLimit, "actual", String.format("%.2f", avgAfter), "ok", cofs.isEmpty() || avgAfter <= cofLimit));
        return map("fleet", analytics.fleet(ms), "uptime", up,
                "cof", map("inspections", cofs.size(), "compliant", compliant, "nonCompliant", cofs.size() - compliant,
                        "compliantPct", cofs.isEmpty() ? 100 : Analytics.round1(100.0 * compliant / cofs.size()), "avgAfter", Math.round(avgAfter * 100) / 100.0, "limit", cofLimit),
                "pm", map("completed", pmDone, "due", pmDue, "overdue", pmOverdue, "compliancePct", pmPct),
                "kpis", kpis, "assets", ms, "runs", runs.findTop20ByOrderByGeneratedAtDesc());
    }

    @GetMapping("/data")
    public Map<String, Object> data(@AuthenticationPrincipal AppUser u, @RequestParam("type") String type,
                                    @RequestParam(name = "zone", required = false) String zone, @RequestParam(name = "division", required = false) String division,
                                    @RequestParam(name = "section", required = false) String section,
                                    @RequestParam(name = "from", required = false) String from, @RequestParam(name = "to", required = false) String to) {
        access.requireModule(u, "reports");
        List<Machine> ms = access.visible(u, zone, division, section);
        Map<Long, Machine> byId = ms.stream().collect(Collectors.toMap(m -> m.id, m -> m));
        Instant[] p = Analytics.period(from, to, 30);
        List<String> cols;
        List<List<Object>> rows = new ArrayList<>();
        String title;
        switch (type) {
            case "assets" -> {
                title = "Asset Health Report";
                cols = List.of("TBL ID", "Serial No.", "Zone", "Division", "Section", "Location / KM", "Curve", "Battery (V)", "Grease (%)", "Status", "Last service");
                for (Machine m : ms) rows.add(Arrays.asList(m.machineCode, m.serialNo, m.zone, m.division, m.section, m.kmChainage, m.curveNo, m.batteryV, m.greasePct, m.status, m.lastServiceAt));
            }
            case "gis" -> {
                title = "GIS / Location Report";
                cols = List.of("TBL ID", "Zone", "Division", "Section", "Line", "Station from", "Station to", "Km", "Curve", "Latitude", "Longitude");
                for (Machine m : ms) rows.add(Arrays.asList(m.machineCode, m.zone, m.division, m.section, m.lineType, m.stationFrom, m.stationTo, m.kmChainage, m.curveNo, m.lat, m.lng));
            }
            case "uptime" -> {
                title = "Uptime & Breakdown Report";
                cols = List.of("TBL ID", "Location / KM", "Category", "Fault", "Started", "Ended", "Down time (hrs)", "Status");
                for (Breakdown b : breakdowns.findAllByOrderByStartAtDesc()) {
                    Machine m = byId.get(b.machineId);
                    if (m == null || b.startAt.isBefore(p[0]) || !b.startAt.isBefore(p[1])) continue;
                    double h = java.time.Duration.between(b.startAt, b.endAt != null ? b.endAt : Instant.now()).toMinutes() / 60.0;
                    rows.add(Arrays.asList(b.machineCode, m.kmChainage, b.category, b.description, b.startAt, b.endAt, Analytics.round1(h), b.status));
                }
            }
            case "service" -> {
                title = "Service & Maintenance Report";
                cols = List.of("WO No.", "TBL ID", "Type", "Issue", "Priority", "Status", "Due date", "Completed", "Assigned to");
                for (WorkOrder w : orders.findAllByOrderByCreatedAtDesc()) {
                    if (!byId.containsKey(w.machineId) || w.createdAt.isBefore(p[0]) || !w.createdAt.isBefore(p[1])) continue;
                    rows.add(Arrays.asList(w.woNo, w.machineCode, w.type, w.issue, w.priority, w.status, w.dueDate, w.completedAt, w.assignedToName));
                }
            }
            case "cof", "compliance" -> {
                title = type.equals("cof") ? "CoF Inspection Report" : "Compliance Report";
                cols = List.of("Report No.", "TBL ID", "Division", "Section", "Km", "Date", "CoF before", "CoF after", "Result", "Status", "Inspector");
                for (CofInspection c : cofRepo.findAllByOrderByInspectionAtDesc()) {
                    if (!byId.containsKey(c.machineId) || c.inspectionAt.isBefore(p[0]) || !c.inspectionAt.isBefore(p[1])) continue;
                    if (type.equals("compliance") && "COMPLIANT".equals(c.result)) continue;
                    rows.add(Arrays.asList(c.reportNo, c.machineCode, c.division, c.section, c.kmChainage, c.inspectionAt, c.cofBefore, c.cofAfter, c.result, c.status, c.inspectorName));
                }
            }
            case "monthly", "performance" -> {
                title = type.equals("monthly") ? "Monthly Operational Report" : "Performance Analytics";
                cols = List.of("Zone", "Division", "Assets", "Uptime assets", "Breakdown assets", "Uptime (%)", "Down time (hrs)", "Breakdowns");
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> div = (List<Map<String, Object>>) analytics.uptime(ms, p[0], p[1]).get("byDivision");
                for (Map<String, Object> d : div) rows.add(Arrays.asList(d.get("zone"), d.get("division"), d.get("total"), d.get("uptimeAssets"), d.get("breakdownAssets"), d.get("uptimePct"), d.get("downtimeHrs"), d.get("breakdowns")));
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown report type");
        }
        return map("title", title, "columns", cols, "rows", rows, "from", p[0], "to", p[1], "count", rows.size());
    }

    @PostMapping("/runs")
    public ReportRun log(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.ReportRunIn in) {
        access.requireModule(u, "reports");
        ReportRun r = new ReportRun();
        r.name = in.name();
        r.type = in.type();
        try {
            r.fromDate = in.from() == null || in.from().isBlank() ? null : LocalDate.parse(in.from());
            r.toDate = in.to() == null || in.to().isBlank() ? null : LocalDate.parse(in.to());
        } catch (java.time.format.DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dates must be written yyyy-mm-dd");
        }
        r.zone = in.zone();
        r.division = in.division();
        r.section = in.section();
        r.generatedBy = u.fullName;
        r.generatedAt = Instant.now();
        audit.record(u.username, "REPORT_GENERATED", in.name(), null, true, in.type());
        return runs.save(r);
    }
}
