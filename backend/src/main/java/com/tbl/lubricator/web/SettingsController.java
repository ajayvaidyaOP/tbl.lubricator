package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.*;
import com.tbl.lubricator.service.AccessService;
import com.tbl.lubricator.service.AuditService;
import com.tbl.lubricator.service.HealthService;
import com.tbl.lubricator.service.SettingsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;

import static com.tbl.lubricator.service.Analytics.map;

/** Settings (thresholds, alert rules, notification recipients) and the Master Data lists (zone, division, section, station). */
@RestController
@RequestMapping("/api")
public class SettingsController {
    private static final Set<String> MASTER_TYPES = Set.of("ZONE", "DIVISION", "SECTION", "STATION");
    private static final List<String> PUBLIC = List.of("org.name", "grease.tankKg", "grease.warn", "grease.crit", "battery.warnV", "battery.critV",
            "service.intervalDays", "cof.compliantMax", "cof.marginalMax", "cof.intervalDays", "cof.minPhotos", "uptime.targetPct");

    private final SettingsService settings;
    private final HealthService health;
    private final RuleRepo ruleRepo;
    private final RecipientRepo recipients;
    private final MasterRepo master;
    private final AccessService access;
    private final AuditService audit;

    public SettingsController(SettingsService settings, HealthService health, RuleRepo ruleRepo, RecipientRepo recipients, MasterRepo master,
                              AccessService access, AuditService audit) {
        this.settings = settings;
        this.health = health;
        this.ruleRepo = ruleRepo;
        this.recipients = recipients;
        this.master = master;
        this.access = access;
        this.audit = audit;
    }

    @GetMapping("/settings/public")
    public Map<String, String> publicSettings(@AuthenticationPrincipal AppUser u) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String k : PUBLIC) out.put(k, settings.get(k));
        return out;
    }

    @GetMapping("/settings")
    public Map<String, String> all(@AuthenticationPrincipal AppUser u) {
        access.requireModule(u, "settings");
        return settings.all();
    }

    @PutMapping("/settings")
    public Map<String, String> save(@AuthenticationPrincipal AppUser u, @RequestBody Map<String, String> in, HttpServletRequest req) {
        access.requireWrite(u, "settings");
        settings.putAll(in);
        audit.record(u.username, "SETTINGS_CHANGED", String.join(",", in.keySet()), req.getRemoteAddr(), true, null);
        return settings.all();
    }

    /* ---- alert rules ---- */
    @GetMapping("/settings/alert-rules")
    public List<Map<String, Object>> rules(@AuthenticationPrincipal AppUser u) {
        access.requireModule(u, "settings", "alerts");
        String[][] labels = {{"pump", "Pump Status"}, {"plc", "PLC Communication"}, {"battery", "Battery Voltage"}, {"solar", "Solar Charge Current"},
                {"grease", "Grease Level"}, {"door", "Door Status"}, {"temperature", "Enclosure Temperature"}, {"sensor", "Sensor Fault"},
                {"service", "Service Due"}, {"cof", "CoF Result"}};
        Map<String, String> c = new HashMap<>();
        c.put("pump", "Missed \u2265 " + settings.get("pump.warnMissed") + " / " + settings.get("pump.critMissed") + " doses (" + settings.get("pump.wheelsPerDose") + " wheels each)");
        c.put("plc", "No data \u2265 " + settings.get("comm.warnMin") + " / " + settings.get("comm.critMin") + " min");
        c.put("battery", "\u2264 " + settings.get("battery.warnV") + " V / \u2264 " + settings.get("battery.critV") + " V, or \u2264 " + settings.get("battery.warnPct") + " %");
        c.put("solar", "\u2264 " + settings.get("solar.warnA") + " A / \u2264 " + settings.get("solar.critA") + " A (daytime)");
        c.put("grease", "\u2264 " + settings.get("grease.warn") + " % / \u2264 " + settings.get("grease.crit") + " %");
        c.put("door", "Open \u2265 " + settings.get("door.openMin") + " min");
        c.put("temperature", "\u2265 " + settings.get("temp.warnC") + " / " + settings.get("temp.critC") + " \u00B0C");
        c.put("sensor", "Reading out of range");
        c.put("service", "Every " + settings.get("service.intervalDays") + " days");
        c.put("cof", "After > " + settings.get("cof.compliantMax") + " marginal, > " + settings.get("cof.marginalMax") + " non-compliant");
        Map<String, AlertRuleConfig> cfg = health.rules();
        List<Map<String, Object>> out = new ArrayList<>();
        for (String[] l : labels) {
            AlertRuleConfig r = cfg.get(l[0]);
            out.add(map("param", l[0], "label", l[1], "condition", c.get(l[0]), "enabled", r == null || r.enabled,
                    "priority", r == null ? Priority.MEDIUM : r.priority, "channels", r == null ? "app" : r.channels));
        }
        return out;
    }

    @PutMapping("/settings/alert-rules/{param}")
    public Map<String, String> setRule(@AuthenticationPrincipal AppUser u, @PathVariable("param") String param, @Valid @RequestBody Dto.RuleIn in, HttpServletRequest req) {
        access.requireWrite(u, "settings");
        if (!health.rules().containsKey(param)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown rule");
        Set<String> okChannels = Set.of("app", "email", "whatsapp", "sms");
        String channels = in.channels() == null ? "app" : Arrays.stream(in.channels().split(",")).map(String::trim).filter(okChannels::contains).distinct().collect(Collectors.joining(","));
        AlertRuleConfig r = ruleRepo.findById(param).orElseThrow();
        r.enabled = in.enabled();
        r.priority = in.priority();
        r.channels = channels.isEmpty() ? "app" : channels;
        ruleRepo.save(r);
        health.reloadRules();
        audit.record(u.username, "ALERT_RULE_CHANGED", param, req.getRemoteAddr(), true, in.priority() + (in.enabled() ? "" : " disabled"));
        return Map.of("status", "ok");
    }

    /* ---- notification recipients ---- */
    @GetMapping("/settings/recipients")
    public List<NotificationRecipient> recipients(@AuthenticationPrincipal AppUser u) {
        access.requireModule(u, "settings");
        return recipients.findAllByOrderByChannelAscNameAsc();
    }

    @PostMapping("/settings/recipients")
    public NotificationRecipient addRecipient(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.RecipientIn in, HttpServletRequest req) {
        access.requireWrite(u, "settings");
        String ch = in.channel().toLowerCase();
        if (!Set.of("email", "whatsapp", "sms", "app").contains(ch)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown channel");
        NotificationRecipient r = new NotificationRecipient();
        r.channel = ch;
        r.name = in.name().trim();
        r.contact = in.contact().trim();
        audit.record(u.username, "RECIPIENT_ADDED", ch, req.getRemoteAddr(), true, r.name);
        return recipients.save(r);
    }

    @DeleteMapping("/settings/recipients/{id}")
    public Map<String, String> removeRecipient(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, HttpServletRequest req) {
        access.requireWrite(u, "settings");
        recipients.deleteById(id);
        audit.record(u.username, "RECIPIENT_REMOVED", String.valueOf(id), req.getRemoteAddr(), true, null);
        return Map.of("status", "ok");
    }

    /* ---- filter options (from the machines each person may see) and master data ---- */
    @GetMapping("/master/filters")
    public Map<String, Object> filters(@AuthenticationPrincipal AppUser u) {
        Map<String, Map<String, Set<String>>> tree = new TreeMap<>();
        for (Machine m : access.visible(u)) {
            if (m.zone == null) continue;
            Map<String, Set<String>> divs = tree.computeIfAbsent(m.zone, k -> new TreeMap<>());
            if (m.division == null) continue;
            Set<String> secs = divs.computeIfAbsent(m.division, k -> new TreeSet<>());
            if (m.section != null) secs.add(m.section);
        }
        return map("tree", tree);
    }

    @GetMapping("/master")
    public List<MasterItem> master(@AuthenticationPrincipal AppUser u, @RequestParam(name = "type", required = false) String type,
                                   @RequestParam(name = "parentId", required = false) Long parentId) {
        if (type == null) return master.findAll();
        if (!MASTER_TYPES.contains(type)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown list");
        return parentId == null ? master.findByTypeOrderByName(type) : master.findByTypeAndParentIdOrderByName(type, parentId);
    }

    @PostMapping("/master")
    public MasterItem addMaster(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.MasterIn in, HttpServletRequest req) {
        access.requireWrite(u, "assets", "settings");
        String type = in.type().toUpperCase();
        if (!MASTER_TYPES.contains(type)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown list");
        if (master.existsByTypeAndNameIgnoreCaseAndParentId(type, in.name().trim(), in.parentId())) throw new ResponseStatusException(HttpStatus.CONFLICT, "Already in the list");
        MasterItem m = new MasterItem();
        m.type = type;
        m.name = in.name().trim();
        m.parentId = in.parentId();
        audit.record(u.username, "MASTER_ADDED", type, req.getRemoteAddr(), true, m.name);
        return master.save(m);
    }

    @DeleteMapping("/master/{id}")
    public Map<String, String> removeMaster(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, HttpServletRequest req) {
        access.requireWrite(u, "assets", "settings");
        if (master.findAll().stream().anyMatch(x -> id.equals(x.parentId))) throw new ResponseStatusException(HttpStatus.CONFLICT, "Remove the items below it first");
        master.deleteById(id);
        audit.record(u.username, "MASTER_REMOVED", String.valueOf(id), req.getRemoteAddr(), true, null);
        return Map.of("status", "ok");
    }
}
