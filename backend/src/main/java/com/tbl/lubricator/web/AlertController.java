package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.*;
import com.tbl.lubricator.service.AccessService;
import com.tbl.lubricator.service.Analytics;
import com.tbl.lubricator.service.SettingsService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

import static com.tbl.lubricator.service.Analytics.map;

@RestController
@RequestMapping("/api/alerts")
public class AlertController {
    private final AlertRepo alerts;
    private final MachineRepo machines;
    private final NotifRepo notifications;
    private final RecipientRepo recipients;
    private final AccessService access;
    private final SettingsService settings;

    public AlertController(AlertRepo alerts, MachineRepo machines, NotifRepo notifications, RecipientRepo recipients,
                           AccessService access, SettingsService settings) {
        this.alerts = alerts;
        this.machines = machines;
        this.notifications = notifications;
        this.recipients = recipients;
        this.access = access;
        this.settings = settings;
    }

    @GetMapping
    public List<AlertEvent> list(@AuthenticationPrincipal AppUser u, @RequestParam(name = "openOnly", defaultValue = "true") boolean openOnly) {
        access.requireModule(u, "alerts");
        Set<Long> ids = access.visible(u).stream().map(m -> m.id).collect(Collectors.toSet());
        List<AlertEvent> all = openOnly ? alerts.findByResolvedAtIsNullOrderByCreatedAtDesc() : alerts.findTop100ByOrderByCreatedAtDesc();
        return all.stream().filter(a -> ids.contains(a.machineId)).toList();
    }

    /** Everything the Alerts & Notifications dashboard shows, limited to the machines the viewer may see. */
    @GetMapping("/summary")
    public Map<String, Object> summary(@AuthenticationPrincipal AppUser u,
                                       @RequestParam(name = "zone", required = false) String zone,
                                       @RequestParam(name = "division", required = false) String division,
                                       @RequestParam(name = "section", required = false) String section,
                                       @RequestParam(name = "from", required = false) String from,
                                       @RequestParam(name = "to", required = false) String to) {
        access.requireModule(u, "alerts");
        List<Machine> ms = access.visible(u, zone, division, section);
        Map<Long, Machine> byId = ms.stream().collect(Collectors.toMap(m -> m.id, m -> m));
        Instant[] p = Analytics.period(from, to, 30);
        List<AlertEvent> all = alerts.findByCreatedAtAfter(p[0].minus(1, ChronoUnit.DAYS)).stream()
                .filter(a -> byId.containsKey(a.machineId) && !a.createdAt.isBefore(p[0]) && a.createdAt.isBefore(p[1])).toList();
        List<AlertEvent> open = alerts.findByResolvedAtIsNullOrderByCreatedAtDesc().stream().filter(a -> byId.containsKey(a.machineId)).toList();

        long high = open.stream().filter(a -> a.priority == Priority.HIGH).count();
        long medium = open.stream().filter(a -> a.priority == Priority.MEDIUM).count();
        long low = open.stream().filter(a -> a.priority == Priority.LOW).count();
        long autoResolved = all.stream().filter(a -> a.resolvedAt != null && a.acknowledgedAt == null).count();

        List<Map<String, Object>> activeRows = new ArrayList<>();
        for (AlertEvent a : open) {
            if (activeRows.size() >= 12) break;
            Machine m = byId.get(a.machineId);
            activeRows.add(map("id", a.id, "createdAt", a.createdAt, "machineId", a.machineId, "machineCode", a.machineCode,
                    "location", (m.kmChainage == null ? "" : m.kmChainage) + (m.curveNo == null ? "" : " (" + m.curveNo + ")"),
                    "alert", a.type.label, "message", a.message, "priority", a.priority, "acknowledged", a.acknowledgedAt != null,
                    "acknowledgedBy", a.acknowledgedBy));
        }

        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = 3; i >= 0; i--) {
            Instant we = p[1].minus(i * 7L, ChronoUnit.DAYS), ws = we.minus(7, ChronoUnit.DAYS);
            List<AlertEvent> w = all.stream().filter(a -> !a.createdAt.isBefore(ws) && a.createdAt.isBefore(we)).toList();
            trend.add(map("label", "W" + (4 - i), "range", ws.atZone(Analytics.IST).format(DateTimeFormatter.ofPattern("dd MMM")),
                    "high", w.stream().filter(a -> a.priority == Priority.HIGH).count(),
                    "medium", w.stream().filter(a -> a.priority == Priority.MEDIUM).count(),
                    "low", w.stream().filter(a -> a.priority == Priority.LOW).count(), "total", w.size()));
        }
        Map<String, Long> cat = all.stream().collect(Collectors.groupingBy(a -> a.category == null ? "Others" : a.category, LinkedHashMap::new, Collectors.counting()));
        List<Map<String, Object>> categories = new ArrayList<>();
        cat.forEach((k, v) -> categories.add(map("name", k, "count", v)));

        List<Map<String, Object>> channels = new ArrayList<>();
        for (String[] c : new String[][]{{"app", "Mobile App / Web"}, {"email", "Email Alerts"}, {"whatsapp", "WhatsApp Alerts"}, {"sms", "SMS Alerts"}}) {
            channels.add(map("key", c[0], "label", c[1], "enabled", settings.bool("notify." + c[0] + ".enabled"),
                    "recipients", recipients.countByChannelAndActiveTrue(c[0]),
                    "note", c[0].equals("app") ? "Delivered in the app" : "Needs a gateway account to send"));
        }
        Set<String> codes = ms.stream().map(m -> m.machineCode).collect(Collectors.toSet());
        List<Map<String, Object>> recent = notifications.findTop20ByOrderByTsDesc().stream().filter(n -> n.machineCode == null || codes.contains(n.machineCode))
                .limit(10).map(n -> map("ts", n.ts, "machineCode", n.machineCode, "message", n.message, "channel", n.channel, "status", n.status)).toList();

        return map("active", open.size(), "high", high, "medium", medium, "low", low,
                "totalNotifications", all.size(), "autoResolved", autoResolved,
                "autoResolvedPct", all.isEmpty() ? 100 : Analytics.round1(100.0 * autoResolved / all.size()),
                "activeAlerts", activeRows, "trend", trend, "categories", categories, "channels", channels, "recent", recent,
                "heatmap", ms.stream().filter(m -> m.lat != null && m.lng != null).toList());
    }

    @PostMapping("/{id}/ack")
    public AlertEvent acknowledge(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id) {
        access.requireWrite(u, "alerts");
        AlertEvent a = alerts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Alert not found"));
        Machine m = machines.findById(a.machineId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        if (!access.canSee(u, m)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Alert not found");
        a.acknowledgedAt = Instant.now();
        a.acknowledgedBy = u.fullName;
        return alerts.save(a);
    }
}
