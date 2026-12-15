package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.GreaseUse;
import com.tbl.lubricator.domain.Machine;
import com.tbl.lubricator.domain.Reading;
import com.tbl.lubricator.repo.GreaseUseRepo;
import com.tbl.lubricator.repo.MachineRepo;
import com.tbl.lubricator.repo.ReadingRepo;
import com.tbl.lubricator.web.Dto;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** Single entry point for machine data. The router feed, the SMS reader and the simulator all call this. */
@Service
public class IngestService {
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private final MachineRepo machines;
    private final ReadingRepo readings;
    private final GreaseUseRepo greaseUse;
    private final BatteryEstimator battery;
    private final HealthService health;
    private final SettingsService settings;

    public IngestService(MachineRepo machines, ReadingRepo readings, GreaseUseRepo greaseUse, BatteryEstimator battery,
                         HealthService health, SettingsService settings) {
        this.machines = machines;
        this.readings = readings;
        this.greaseUse = greaseUse;
        this.battery = battery;
        this.health = health;
        this.settings = settings;
    }

    public Machine ingest(Dto.ReadingIn in) {
        Machine m = machines.findByMachineCode(in.machineCode().trim()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown machine " + in.machineCode()));
        Instant now = Instant.now();
        Instant ts = in.ts() != null ? in.ts() : now;
        // a time far in the future would hide a later communication loss; very old data is not "live"
        if (ts.isAfter(now.plus(5, ChronoUnit.MINUTES)) || ts.isBefore(now.minus(7, ChronoUnit.DAYS))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reading time is out of range");
        }

        boolean charging = in.charging() != null ? in.charging()
                : in.batteryV() != null ? in.batteryV() >= settings.dbl("charging.detectV")
                : Boolean.TRUE.equals(m.charging);   // event messages carry no battery value: keep the last known state
        boolean pump = Boolean.TRUE.equals(in.pumpOn());
        Double pct = m.batteryPct;   // keep the last known value when this message carries no battery voltage (boxed on purpose: it can be null)
        if (in.batteryV() != null) pct = Double.valueOf(battery.estimate(m.batteryPct, in.batteryV(), charging, pump));

        Reading r = new Reading();
        r.machineCode = m.machineCode;
        r.ts = ts;
        r.batteryV = in.batteryV();
        r.batteryPct = pct;
        r.solarA = in.solarA();
        r.tempC = in.tempC();
        r.greasePct = in.greasePct();
        r.charging = charging;
        r.pumpOn = in.pumpOn();
        r.door1 = in.door1();
        r.door2 = in.door2();
        r.door3 = in.door3();
        r.wheelCount = in.wheelCount();
        r.pumpRuns = in.pumpRuns();
        r.signalDbm = in.signalDbm();
        readings.save(r);

        // the machine row only follows readings that are not older than the last one received
        if (m.lastSeen == null || !ts.isBefore(m.lastSeen)) {
            // a drop in grease level is consumption; a rise is a refill
            if (in.greasePct() != null && m.greasePct != null && in.greasePct() < m.greasePct - 0.04) {
                GreaseUse g = new GreaseUse();
                g.machineCode = m.machineCode;
                g.ts = ts;
                g.kg = (m.greasePct - in.greasePct()) / 100.0 * settings.dbl("grease.tankKg");
                greaseUse.save(g);
            }
            if (in.batteryV() != null) { m.batteryV = in.batteryV(); m.batteryPct = pct; }
            if (in.solarA() != null) m.solarA = in.solarA();
            if (in.tempC() != null) m.tempC = in.tempC();
            if (in.greasePct() != null) m.greasePct = in.greasePct();
            m.charging = charging;
            if (in.pumpOn() != null) m.pumpOn = in.pumpOn();
            if (in.door1() != null) m.door1 = in.door1();
            if (in.door2() != null) m.door2 = in.door2();
            if (in.door3() != null) m.door3 = in.door3();
            if (in.wheelCount() != null) {
                LocalDate today = ts.atZone(IST).toLocalDate();
                if (m.wheelBaseDate == null || !m.wheelBaseDate.equals(today)) { m.wheelBase = in.wheelCount(); m.wheelBaseDate = today; }
                m.wheelCount = in.wheelCount();
            }
            if (in.pumpRuns() != null) m.pumpRuns = in.pumpRuns();
            if (in.signalDbm() != null) m.signalDbm = in.signalDbm();
            boolean anyDoorOpen = Boolean.TRUE.equals(m.door1) || Boolean.TRUE.equals(m.door2) || Boolean.TRUE.equals(m.door3);
            if (anyDoorOpen) { if (m.doorOpenSince == null) m.doorOpenSince = ts; } else m.doorOpenSince = null;
            m.lastSeen = ts;
            machines.save(m);
        }
        health.refresh(m.id);
        return machines.findById(m.id).orElse(m);
    }

    /** Applies Genie Pro event messages (pump, doors, train, tank level) to the machine and returns the updated machine. */
    public Machine ingestEvents(String machineCode, List<SmsParser.Event> events) {
        Machine m = machines.findByMachineCode(machineCode.trim()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown machine " + machineCode));
        Boolean pump = null, d1 = null, d2 = null, d3 = null;
        Long runs = null;
        Double grease = null;
        long trains = 0;
        for (SmsParser.Event e : events) {
            switch (e.kind()) {
                case PUMP -> {
                    pump = e.state();
                    if (e.state()) runs = (runs != null ? runs : m.pumpRuns != null ? m.pumpRuns : 0L) + 1;
                }
                case DOOR_TANK -> d1 = e.state();
                case DOOR_CANOPY -> d2 = e.state();
                case DOOR_PLC -> d3 = e.state();
                case TANK_LOW -> {
                    double warn = settings.dbl("grease.warn");
                    if (m.greasePct == null || m.greasePct > warn) grease = warn;   // the device only says "low", so show the warning level
                }
                case TRAIN -> trains++;
            }
        }
        Machine out = ingest(new Dto.ReadingIn(m.machineCode, null, null, grease, null, null, d1, d2, d3, pump, null, runs, null, null));
        if (trains > 0) {
            out.trainCount = (out.trainCount == null ? 0 : out.trainCount) + trains;
            out.lastTrainAt = Instant.now();
            machines.save(out);
        }
        return out;
    }

    /**
     * Applies the Genie Pro status registers 27..34 as read by the router over Modbus. A value of 500 or more means "on".
     * 27 tank level high, 28 tank level low, 29 train passed, 30 pump, 31 canopy door, 32 PLC door, 33 tank door, 34 system healthy.
     * regs[0] is register 27; a missing value is null.
     */
    public Machine ingestRegisters(String machineCode, Integer[] regs) {
        Machine m = machines.findByMachineCode(machineCode.trim()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown machine " + machineCode));
        Boolean high = on(regs, 27), low = on(regs, 28), train = on(regs, 29), pump = on(regs, 30);
        Boolean canopy = on(regs, 31), plc = on(regs, 32), tank = on(regs, 33);
        Double grease = null;
        double warn = settings.dbl("grease.warn");
        // the controller only says high or low: low shows the warning level, high after a low means the tank was refilled
        if (Boolean.TRUE.equals(low) && (m.greasePct == null || m.greasePct > warn)) grease = warn;
        else if (Boolean.TRUE.equals(high) && !Boolean.TRUE.equals(low) && (m.greasePct == null || m.greasePct <= warn)) grease = 100.0;
        Long runs = Boolean.TRUE.equals(pump) && !Boolean.TRUE.equals(m.pumpOn) ? (m.pumpRuns == null ? 0L : m.pumpRuns) + 1 : null;
        Machine out = ingest(new Dto.ReadingIn(m.machineCode, null, null, grease, null, null, tank, canopy, plc, pump, null, runs, null, null));
        if (train != null) {
            boolean rising = train && !Boolean.TRUE.equals(out.trainSignal);
            if (rising) { out.trainCount = (out.trainCount == null ? 0 : out.trainCount) + 1; out.lastTrainAt = Instant.now(); }
            if (rising || !train.equals(out.trainSignal)) { out.trainSignal = train; machines.save(out); }
        }
        return out;
    }

    private static Boolean on(Integer[] regs, int register) {
        int i = register - 27;
        return i < regs.length && regs[i] != null ? regs[i] >= 500 : null;
    }
}
