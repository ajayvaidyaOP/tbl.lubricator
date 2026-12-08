package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.Machine;
import com.tbl.lubricator.repo.MachineRepo;
import com.tbl.lubricator.web.Dto;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Demo data so the dashboards work without hardware. Drives machines marked simulated.
 * TBL-ZEN-005 stays silent (communication loss) and TBL-ZEN-012 never runs its pump (lubricator failure).
 */
@Component
@ConditionalOnProperty(prefix = "tbl.simulator", name = "enabled", havingValue = "true")
public class Simulator {
    private static final Set<String> SILENT = Set.of("TBL-ZEN-005");
    private static final Set<String> PUMP_BROKEN = Set.of("TBL-ZEN-012");
    private static final Set<String> LOW_BATTERY = Set.of("TBL-ZEN-006");

    private static class Sim {
        double rest = 13.2, grease = 80;
        long wheels = 0, runs = 0;
    }

    private final MachineRepo machines;
    private final IngestService ingest;
    private final Random rnd = new Random();
    private final Map<String, Sim> state = new HashMap<>();

    public Simulator(MachineRepo machines, IngestService ingest) {
        this.machines = machines;
        this.ingest = ingest;
    }

    @Scheduled(fixedDelayString = "${tbl.simulator.interval-ms}", initialDelay = 8000)
    public void tick() {
        int hour = LocalTime.now(ZoneId.of("Asia/Kolkata")).getHour();
        boolean sun = hour >= 9 && hour < 16;
        for (Machine m : machines.findAll()) {
            if (!m.simulated || SILENT.contains(m.machineCode)) continue;
            Sim s = state.computeIfAbsent(m.machineCode, k -> {
                Sim n = new Sim();
                if (m.batteryV != null) n.rest = Math.min(m.batteryV, 13.3);
                if (m.greasePct != null) n.grease = m.greasePct;
                if (m.wheelCount != null) n.wheels = m.wheelCount;
                if (m.pumpRuns != null) n.runs = m.pumpRuns;
                return n;
            });
            s.wheels += rnd.nextInt(60);
            boolean pump = false;
            if (!PUMP_BROKEN.contains(m.machineCode) && s.wheels / 300 > s.runs) {
                s.runs = s.wheels / 300;
                pump = true;
                s.grease = Math.max(0, s.grease - 0.6);
            }
            double floor = LOW_BATTERY.contains(m.machineCode) ? 12.3 : 13.05;
            s.rest = sun ? Math.min(13.35, s.rest + 0.01) : Math.max(floor, s.rest - 0.004);
            double v = s.rest + (sun ? 0.9 : 0) - (pump ? 0.25 : 0) + (rnd.nextDouble() - 0.5) * 0.06;
            double solar = sun ? 2.2 + rnd.nextDouble() * 1.4 : 0.0;
            double temp = 30 + (sun ? 9 : 0) + rnd.nextDouble() * 3;
            ingest.ingest(new Dto.ReadingIn(m.machineCode, Instant.now(),
                    Math.round(v * 100) / 100.0, Math.round(s.grease * 10) / 10.0,
                    Math.round(solar * 10) / 10.0, Math.round(temp * 10) / 10.0,
                    rnd.nextInt(200) < 2, false, false, pump, s.wheels, s.runs, -70 - rnd.nextInt(25), sun));
        }
    }
}
