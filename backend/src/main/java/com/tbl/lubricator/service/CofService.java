package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.CofInspection;
import com.tbl.lubricator.domain.Machine;
import com.tbl.lubricator.repo.CofRepo;
import com.tbl.lubricator.repo.MachineRepo;
import org.springframework.stereotype.Service;

/** CoF (Coefficient of Friction) rules of IRS:T-48 Rev. 7 and report numbering. Limits come from Settings. */
@Service
public class CofService {
    private final CofRepo repo;
    private final MachineRepo machines;
    private final SettingsService settings;
    private final HealthService health;

    public CofService(CofRepo repo, MachineRepo machines, SettingsService settings, HealthService health) {
        this.repo = repo;
        this.machines = machines;
        this.settings = settings;
        this.health = health;
    }

    public static Double avg(Double a, Double b) {
        if (a == null && b == null) return null;
        if (a == null) return b;
        if (b == null) return a;
        return (a + b) / 2.0;
    }

    public static Double round3(Double v) {
        return v == null ? null : Math.round(v * 1000.0) / 1000.0;
    }

    /** CoF after lubrication: up to 0.25 compliant, above 0.25 up to 0.30 marginal, above 0.30 non-compliant. */
    public String classify(Double after) {
        if (after == null) return null;
        if (after <= settings.dbl("cof.compliantMax") + 1e-9) return "COMPLIANT";
        if (after <= settings.dbl("cof.marginalMax") + 1e-9) return "MARGINAL";
        return "NON_COMPLIANT";
    }

    /** COF/CR/MB/2026-0148: zone initials, year, running number of that zone and year. */
    public synchronized String nextReportNo(String zone, int year) {
        StringBuilder code = new StringBuilder();
        if (zone != null) for (String w : zone.trim().split("\\s+")) if (!w.isEmpty() && code.length() < 3) code.append(Character.toUpperCase(w.charAt(0)));
        if (code.length() == 0) code.append("XX");
        String prefix = "COF/" + code + "/MB/" + year + "-";
        return prefix + String.format("%04d", repo.countByReportNoStartingWith(prefix) + 1);
    }

    /** Fills the averages and the result from the six readings. */
    public void compute(CofInspection c) {
        c.cofBefore = round3(avg(c.p1Left, c.p1Right));
        c.cofMid = round3(avg(c.p2Left, c.p2Right));
        c.cofAfter = round3(avg(c.p3Left, c.p3Right));
        c.result = classify(c.cofAfter);
    }

    /** Keeps the machine's last CoF result up to date (this feeds the CoF alerts and the machine status). */
    public void applyToMachine(CofInspection c) {
        Machine m = machines.findById(c.machineId).orElse(null);
        if (m == null) return;
        if (m.lastCofAt == null || !c.inspectionAt.isBefore(m.lastCofAt)) {
            m.lastCofAt = c.inspectionAt;
            m.lastCofResult = c.result;
            m.lastCofValue = c.cofAfter;
            machines.save(m);
        }
        health.refresh(m.id);
    }
}
