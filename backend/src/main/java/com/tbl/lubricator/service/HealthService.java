package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Turns a machine's latest values into a status colour, keeps the alert list in step, opens and closes breakdowns,
 * and writes notifications. All limits come from Settings.
 */
@Service
public class HealthService {
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Map<String, Priority> RULE_DEFAULTS = new LinkedHashMap<>();
    static {
        RULE_DEFAULTS.put("pump", Priority.HIGH);
        RULE_DEFAULTS.put("plc", Priority.HIGH);
        RULE_DEFAULTS.put("battery", Priority.MEDIUM);
        RULE_DEFAULTS.put("solar", Priority.MEDIUM);
        RULE_DEFAULTS.put("grease", Priority.MEDIUM);
        RULE_DEFAULTS.put("door", Priority.LOW);
        RULE_DEFAULTS.put("temperature", Priority.MEDIUM);
        RULE_DEFAULTS.put("sensor", Priority.MEDIUM);
        RULE_DEFAULTS.put("service", Priority.LOW);
        RULE_DEFAULTS.put("cof", Priority.HIGH);
    }

    private final SettingsService settings;
    private final MachineRepo machines;
    private final AlertRepo alerts;
    private final BreakdownRepo breakdowns;
    private final RuleRepo rules;
    private final NotifRepo notifications;
    private volatile Map<String, AlertRuleConfig> ruleCache;

    public HealthService(SettingsService settings, MachineRepo machines, AlertRepo alerts, BreakdownRepo breakdowns,
                         RuleRepo rules, NotifRepo notifications) {
        this.settings = settings;
        this.machines = machines;
        this.alerts = alerts;
        this.breakdowns = breakdowns;
        this.rules = rules;
        this.notifications = notifications;
    }

    public record Result(Status status, Map<AlertType, String> active) {}

    public Map<String, AlertRuleConfig> rules() {
        Map<String, AlertRuleConfig> c = ruleCache;
        if (c != null) return c;
        synchronized (this) {
            if (rules.count() == 0) {
                RULE_DEFAULTS.forEach((k, p) -> {
                    AlertRuleConfig r = new AlertRuleConfig();
                    r.paramKey = k;
                    r.priority = p;
                    r.channels = "app";
                    rules.save(r);
                });
            }
            Map<String, AlertRuleConfig> m = new LinkedHashMap<>();
            rules.findAll().forEach(r -> m.put(r.paramKey, r));
            ruleCache = m;
            return m;
        }
    }

    public void reloadRules() {
        ruleCache = null;
    }

    private AlertRuleConfig rule(AlertType t) {
        AlertRuleConfig r = rules().get(t.param);
        if (r != null) return r;
        AlertRuleConfig d = new AlertRuleConfig();
        d.paramKey = t.param;
        d.priority = t.priority;
        return d;
    }

    public boolean serviceDue(Machine m, Instant now) {
        return m.lastServiceAt != null && m.lastServiceAt.isBefore(now.minus(settings.intv("service.intervalDays"), ChronoUnit.DAYS));
    }

    public Result evaluate(Machine m, Instant now) {
        Map<AlertType, String> a = new EnumMap<>(AlertType.class);
        if (m.lastSeen == null) return new Result(m.underService ? Status.UNDER_SERVICE : Status.PENDING, a);

        long silent = ChronoUnit.MINUTES.between(m.lastSeen, now);
        if (silent >= settings.intv("comm.critMin")) a.put(AlertType.COMM_LOSS, "No data for " + silent + " minutes");
        else if (silent >= settings.intv("comm.warnMin")) a.put(AlertType.COMM_DELAY, "No data for " + silent + " minutes");

        boolean pump = Boolean.TRUE.equals(m.pumpOn);   // voltage dips briefly under pump load
        if (m.batteryV != null) {
            if (m.batteryV < 5 || m.batteryV > 20) {
                a.put(AlertType.SENSOR_FAULT, "Battery voltage reading out of range");
            } else if (m.batteryV < settings.dbl("battery.critV")) {
                a.put(AlertType.POWER_CRITICAL, "Battery " + m.batteryV + " V is below the critical limit");
            } else if (!pump && (m.batteryV < settings.dbl("battery.warnV")
                    || (m.batteryPct != null && !Boolean.TRUE.equals(m.charging) && m.batteryPct <= settings.dbl("battery.warnPct")))) {
                a.put(AlertType.POWER_LOW, "Battery " + m.batteryV + " V (est. " + Math.round(m.batteryPct == null ? 0 : m.batteryPct) + " %) is low");
            }
        }
        int hour = now.atZone(IST).getHour();
        if (m.solarA != null && hour >= settings.intv("solar.fromHour") && hour < settings.intv("solar.toHour")) {
            if (m.solarA <= settings.dbl("solar.critA")) a.put(AlertType.SOLAR_CRITICAL, "Solar charge current " + m.solarA + " A in daytime");
            else if (m.solarA <= settings.dbl("solar.warnA")) a.put(AlertType.SOLAR_LOW, "Solar charge current " + m.solarA + " A");
        }
        if (m.tempC != null) {
            if (m.tempC >= settings.dbl("temp.critC")) a.put(AlertType.TEMP_CRITICAL, "Enclosure " + m.tempC + " \u00B0C");
            else if (m.tempC >= settings.dbl("temp.warnC")) a.put(AlertType.TEMP_HIGH, "Enclosure " + m.tempC + " \u00B0C");
        }
        if (m.greasePct != null) {
            if (m.greasePct < 0 || m.greasePct > 100) a.put(AlertType.SENSOR_FAULT, "Grease level reading out of range");
            else if (m.greasePct <= settings.dbl("grease.crit")) a.put(AlertType.GREASE_EMPTY, "Grease level is " + Math.round(m.greasePct) + " %");
            else if (m.greasePct <= settings.dbl("grease.warn")) a.put(AlertType.GREASE_LOW, "Grease level is " + Math.round(m.greasePct) + " %");
        }
        if (m.doorOpenSince != null && ChronoUnit.MINUTES.between(m.doorOpenSince, now) >= settings.intv("door.openMin")) {
            a.put(AlertType.DOOR_OPEN, "Door " + (Boolean.TRUE.equals(m.door1) ? "1 " : "") + (Boolean.TRUE.equals(m.door2) ? "2 " : "")
                    + (Boolean.TRUE.equals(m.door3) ? "3 " : "") + "is open");
        }
        int perDose = settings.intv("pump.wheelsPerDose");
        if (m.wheelCount != null && m.pumpRuns != null && perDose > 0) {
            long missed = m.wheelCount / perDose - m.pumpRuns;
            if (missed >= settings.intv("pump.critMissed")) a.put(AlertType.LUBRICATOR_FAILURE, "Pump has not run after the expected wheel count");
            else if (missed >= settings.intv("pump.warnMissed")) a.put(AlertType.PUMP_WARN, "Pump missed a cycle");
        }
        if (serviceDue(m, now)) a.put(AlertType.SERVICE_DUE, "Service interval of " + settings.intv("service.intervalDays") + " days has passed");
        if ("NON_COMPLIANT".equals(m.lastCofResult)) a.put(AlertType.COF_NON_COMPLIANT, "Last CoF " + m.lastCofValue + " is above the limit");
        else if ("MARGINAL".equals(m.lastCofResult)) a.put(AlertType.COF_MARGINAL, "Last CoF " + m.lastCofValue + " is marginal");

        a.keySet().removeIf(t -> !rule(t).enabled);

        Status status = Status.GREEN;
        for (AlertType t : a.keySet()) {
            if (t.severity == Status.RED) { status = Status.RED; break; }
            if (t.severity == Status.YELLOW) status = Status.YELLOW;
        }
        return new Result(m.underService ? Status.UNDER_SERVICE : status, a);
    }

    /** Re-evaluates one machine from the stored row (always reloads, so it never overwrites newer readings). */
    @Transactional
    public void refresh(Long machineId) {
        Machine m = machines.findById(machineId).orElse(null);
        if (m == null) return;
        Instant now = Instant.now();
        Result r = evaluate(m, now);
        m.status = r.status();
        m.statusReason = String.join("; ", r.active().values());
        machines.save(m);
        syncAlerts(m, r.active(), now);
        syncBreakdown(m, r.active(), now);
    }

    private void syncAlerts(Machine m, Map<AlertType, String> active, Instant now) {
        Set<AlertType> stillOpen = new HashSet<>();
        for (AlertEvent e : alerts.findByMachineIdAndResolvedAtIsNull(m.id)) {
            if (active.containsKey(e.type)) stillOpen.add(e.type);
            else { e.resolvedAt = now; alerts.save(e); }
        }
        active.forEach((type, message) -> {
            if (stillOpen.contains(type)) return;
            AlertRuleConfig rule = rule(type);
            AlertEvent e = new AlertEvent();
            e.machineId = m.id;
            e.machineCode = m.machineCode;
            e.type = type;
            e.severity = type.severity;
            e.priority = rule.priority;
            e.category = type.category;
            e.message = message;
            e.createdAt = now;
            alerts.save(e);
            notify(m, type, message, rule, now);
        });
    }

    private void notify(Machine m, AlertType type, String message, AlertRuleConfig rule, Instant now) {
        String channels = rule.channels == null || rule.channels.isBlank() ? "app" : rule.channels;
        for (String ch : channels.split(",")) {
            ch = ch.trim();
            if (ch.isEmpty() || (!ch.equals("app") && !settings.bool("notify." + ch + ".enabled"))) continue;
            Notification n = new Notification();
            n.ts = now;
            n.machineCode = m.machineCode;
            n.message = type.label + " at " + (m.kmChainage == null ? m.machineCode : m.kmChainage) + ": " + message;
            n.channel = ch;
            n.status = ch.equals("app") ? "Delivered" : "Pending provider";   // e-mail / SMS / WhatsApp need a gateway account
            notifications.save(n);
        }
    }

    /** A machine that turns non-functional opens a breakdown; when the red condition clears the automatic breakdown is closed. */
    private void syncBreakdown(Machine m, Map<AlertType, String> active, Instant now) {
        AlertType red = active.keySet().stream().filter(t -> t.severity == Status.RED).findFirst().orElse(null);
        List<Breakdown> open = breakdowns.findByMachineIdAndEndAtIsNull(m.id);
        if (red != null && open.isEmpty()) {
            Breakdown b = new Breakdown();
            b.machineId = m.id;
            b.machineCode = m.machineCode;
            b.category = red.category;
            b.description = active.get(red);
            b.priority = rule(red).priority;
            b.startAt = now;
            b.auto = true;
            b.status = "OPEN";
            b.raisedBy = "System";
            breakdowns.save(b);
        } else if (red == null) {
            for (Breakdown b : open) {
                if (!b.auto) continue;
                b.endAt = now;
                b.status = "RESOLVED";
                b.resolvedBy = "System";
                b.resolution = "Condition cleared automatically";
                breakdowns.save(b);
            }
        }
    }
}
