package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.Breakdown;
import com.tbl.lubricator.domain.Machine;
import com.tbl.lubricator.repo.BreakdownRepo;
import com.tbl.lubricator.repo.GreaseUseRepo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Fleet counts, uptime, MTBF and MTTR for the dashboards. Pilot-scale: computed on request from the stored rows. */
@Service
public class Analytics {
    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private final BreakdownRepo breakdowns;
    private final GreaseUseRepo grease;
    private final HealthService health;
    private final SettingsService settings;

    public Analytics(BreakdownRepo breakdowns, GreaseUseRepo grease, HealthService health, SettingsService settings) {
        this.breakdowns = breakdowns;
        this.grease = grease;
        this.health = health;
        this.settings = settings;
    }

    /** map("a", 1, "b", 2) keeps the order given. */
    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    public static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /** from / to as yyyy-MM-dd. Returns [start of first day, start of the day after the last day] in India time. */
    public static Instant[] period(String from, String to, int defaultDays) {
        try {
            LocalDate t = to == null || to.isBlank() ? LocalDate.now(IST) : LocalDate.parse(to);
            LocalDate f = from == null || from.isBlank() ? t.minusDays(defaultDays) : LocalDate.parse(from);
            if (f.isAfter(t)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The start date is after the end date");
            return new Instant[]{f.atStartOfDay(IST).toInstant(), t.plusDays(1).atStartOfDay(IST).toInstant()};
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dates must be written yyyy-mm-dd");
        }
    }

    public Map<String, Object> fleet(List<Machine> ms) {
        Instant now = Instant.now();
        int green = 0, yellow = 0, red = 0, under = 0, pending = 0, due = 0;
        for (Machine m : ms) {
            switch (m.status) {
                case GREEN -> green++;
                case YELLOW -> yellow++;
                case RED -> red++;
                case UNDER_SERVICE -> under++;
                default -> pending++;
            }
            if (health.serviceDue(m, now)) due++;
        }
        Instant monthStart = LocalDate.now(IST).withDayOfMonth(1).atStartOfDay(IST).toInstant();
        double kg = ms.isEmpty() ? 0 : grease.sumSince(monthStart, ms.stream().map(m -> m.machineCode).toList());
        double litres = kg / settings.dbl("grease.densityKgPerL");
        return map("total", ms.size(), "operational", green, "attention", yellow, "nonFunctional", red, "underService", under,
                "pending", pending, "dueForService", due, "lubricantLitres", round1(litres));
    }

    static double hrs(Breakdown b, Instant from, Instant to, Instant now) {
        Instant s = b.startAt.isAfter(from) ? b.startAt : from;
        Instant e0 = b.endAt != null ? b.endAt : now;
        Instant e = e0.isBefore(to) ? e0 : to;
        return e.isAfter(s) ? Duration.between(s, e).toMinutes() / 60.0 : 0;
    }

    public Map<String, Object> uptime(List<Machine> ms, Instant from, Instant to) {
        Instant now = Instant.now();
        Instant end = to.isAfter(now) ? now : to;
        if (!end.isAfter(from)) end = from.plus(1, ChronoUnit.HOURS);
        final Instant fEnd = end;
        Map<Long, Machine> byId = ms.stream().collect(Collectors.toMap(m -> m.id, m -> m));
        List<Breakdown> bds = breakdowns.findAllByOrderByStartAtDesc().stream().filter(b -> byId.containsKey(b.machineId)).toList();

        double periodHrs = Duration.between(from, fEnd).toMinutes() / 60.0;
        double totalHrs = ms.size() * periodHrs;
        double down = 0;
        int count = 0;
        Map<String, Integer> cat = new LinkedHashMap<>();
        for (Breakdown b : bds) {
            down += hrs(b, from, fEnd, now);
            if (!b.startAt.isBefore(from) && b.startAt.isBefore(fEnd)) {
                count++;
                cat.merge(b.category == null ? "Others" : b.category, 1, Integer::sum);
            }
        }
        long breakdownAssets = bds.stream().filter(b -> b.endAt == null).map(b -> b.machineId).distinct().count();
        double uptimePct = totalHrs <= 0 ? 100 : Math.max(0, Math.min(100, 100 * (1 - down / totalHrs)));
        double upHrs = Math.max(0, totalHrs - down);
        double mtbf = count == 0 ? upHrs : upHrs / count;
        double mttr = count == 0 ? 0 : down / count;

        List<Map<String, Object>> weekly = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            Instant we = fEnd.minus(i * 7L, ChronoUnit.DAYS);
            Instant ws = we.minus(7, ChronoUnit.DAYS);
            double d = 0;
            for (Breakdown b : bds) d += hrs(b, ws, we, now);
            double tot = ms.size() * 168.0;
            weekly.add(map("label", ws.atZone(IST).format(DateTimeFormatter.ofPattern("dd MMM")),
                    "uptimePct", round1(tot <= 0 ? 100 : Math.max(0, 100 * (1 - d / tot))), "downtimeHrs", round1(d)));
        }

        List<Map<String, Object>> monthly = new ArrayList<>();
        YearMonth cur = YearMonth.now(IST);
        for (int k = 6; k >= 0; k--) {
            YearMonth ym = cur.minusMonths(k);
            Instant a = ym.atDay(1).atStartOfDay(IST).toInstant();
            Instant z = ym.plusMonths(1).atDay(1).atStartOfDay(IST).toInstant();
            int n = 0;
            double d = 0;
            for (Breakdown b : bds) {
                if (!b.startAt.isBefore(a) && b.startAt.isBefore(z)) n++;
                d += hrs(b, a, z, now);
            }
            monthly.add(map("label", ym.format(DateTimeFormatter.ofPattern("MMM-yy")), "breakdowns", n, "downtimeHrs", round1(d)));
        }

        Map<String, List<Machine>> groups = new LinkedHashMap<>();
        for (Machine m : ms) groups.computeIfAbsent(nz(m.zone) + "|" + nz(m.division), k -> new ArrayList<>()).add(m);
        List<Map<String, Object>> byDivision = new ArrayList<>();
        groups.forEach((key, list) -> {
            Set<Long> ids = list.stream().map(m -> m.id).collect(Collectors.toSet());
            double dd = 0;
            int n = 0;
            for (Breakdown b : bds) {
                if (!ids.contains(b.machineId)) continue;
                dd += hrs(b, from, fEnd, now);
                if (!b.startAt.isBefore(from) && b.startAt.isBefore(fEnd)) n++;
            }
            long open = bds.stream().filter(b -> b.endAt == null && ids.contains(b.machineId)).map(b -> b.machineId).distinct().count();
            double tot = list.size() * periodHrs;
            String[] zd = key.split("\\|", -1);
            byDivision.add(map("zone", zd[0], "division", zd[1], "total", list.size(), "uptimeAssets", list.size() - open,
                    "breakdownAssets", open, "uptimePct", round1(tot <= 0 ? 100 : Math.max(0, 100 * (1 - dd / tot))),
                    "downtimeHrs", round1(dd), "breakdowns", n));
        });

        List<Map<String, Object>> recent = new ArrayList<>();
        for (Breakdown b : bds) {
            if (recent.size() >= 8) break;
            Machine m = byId.get(b.machineId);
            double h = Duration.between(b.startAt, b.endAt != null ? b.endAt : now).toMinutes() / 60.0;
            recent.add(map("id", b.id, "machineId", b.machineId, "machineCode", b.machineCode,
                    "location", nz(m.kmChainage) + (m.curveNo == null ? "" : " (" + m.curveNo + ")"),
                    "category", b.category, "fault", b.description, "downHrs", round1(h), "status", b.status,
                    "priority", b.priority, "startAt", b.startAt, "endAt", b.endAt, "auto", b.auto));
        }

        List<Map<String, Object>> categories = new ArrayList<>();
        cat.forEach((k, v) -> categories.add(map("name", k, "count", v)));
        return map("totalAssets", ms.size(), "breakdownAssets", breakdownAssets, "uptimeAssets", ms.size() - breakdownAssets,
                "uptimePct", round1(uptimePct), "breakdownPct", round1(100 - uptimePct), "downtimeHrs", round1(down),
                "breakdowns", count, "mtbf", Math.round(mtbf), "mttr", round1(mttr),
                "operationalDays", Math.round(upHrs / 24), "breakdownDays", Math.round(down / 24),
                "targetPct", settings.dbl("uptime.targetPct"), "weekly", weekly, "monthly", monthly,
                "categories", categories, "byDivision", byDivision, "recent", recent);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
