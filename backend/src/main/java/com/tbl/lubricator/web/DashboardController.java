package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.AlertRepo;
import com.tbl.lubricator.service.AccessService;
import com.tbl.lubricator.service.Analytics;
import com.tbl.lubricator.service.SettingsService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static com.tbl.lubricator.service.Analytics.map;

/** One call feeds Dashboard, Live Monitoring and the GIS Map: fleet counts, uptime, every visible asset, alerts, division table. */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {
    private final AccessService access;
    private final Analytics analytics;
    private final AlertRepo alerts;
    private final SettingsService settings;

    public DashboardController(AccessService access, Analytics analytics, AlertRepo alerts, SettingsService settings) {
        this.access = access;
        this.analytics = analytics;
        this.alerts = alerts;
        this.settings = settings;
    }

    @GetMapping("/overview")
    public Map<String, Object> overview(@AuthenticationPrincipal AppUser u,
                                        @RequestParam(name = "zone", required = false) String zone,
                                        @RequestParam(name = "division", required = false) String division,
                                        @RequestParam(name = "section", required = false) String section,
                                        @RequestParam(name = "from", required = false) String from,
                                        @RequestParam(name = "to", required = false) String to) {
        access.requireModule(u, "dashboard", "live");
        List<Machine> ms = access.visible(u, zone, division, section).stream()
                .sorted(Comparator.comparing((Machine m) -> m.machineCode)).toList();
        Instant[] p = Analytics.period(from, to, 30);

        List<Map<String, Object>> latest = new ArrayList<>();
        if (access.hasModule(u, "alerts")) {
            Set<Long> ids = ms.stream().map(m -> m.id).collect(Collectors.toSet());
            for (AlertEvent a : alerts.findByResolvedAtIsNullOrderByCreatedAtDesc()) {
                if (!ids.contains(a.machineId)) continue;
                if (latest.size() >= 6) break;
                latest.add(map("id", a.id, "machineId", a.machineId, "machineCode", a.machineCode, "label", a.type.label,
                        "message", a.message, "priority", a.priority, "createdAt", a.createdAt));
            }
        }
        return map("fleet", analytics.fleet(ms), "uptime", analytics.uptime(ms, p[0], p[1]), "assets", ms, "alerts", latest,
                "divisions", divisionRows(ms), "serviceIntervalDays", settings.intv("service.intervalDays"),
                "tankKg", settings.dbl("grease.tankKg"));
    }

    static List<Map<String, Object>> divisionRows(List<Machine> ms) {
        Map<String, List<Machine>> g = new LinkedHashMap<>();
        for (Machine m : ms) g.computeIfAbsent((m.zone == null ? "" : m.zone) + "|" + (m.division == null ? "" : m.division), k -> new ArrayList<>()).add(m);
        List<Map<String, Object>> rows = new ArrayList<>();
        g.forEach((k, list) -> {
            String[] zd = k.split("\\|", -1);
            rows.add(map("zone", zd[0], "division", zd[1], "total", list.size(),
                    "operational", list.stream().filter(m -> m.status == Status.GREEN).count(),
                    "attention", list.stream().filter(m -> m.status == Status.YELLOW).count(),
                    "nonFunctional", list.stream().filter(m -> m.status == Status.RED).count(),
                    "underService", list.stream().filter(m -> m.status == Status.UNDER_SERVICE).count()));
        });
        return rows;
    }
}
