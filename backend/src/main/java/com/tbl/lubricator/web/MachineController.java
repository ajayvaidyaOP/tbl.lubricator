package com.tbl.lubricator.web;

import com.tbl.lubricator.config.Hashing;
import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.*;
import com.tbl.lubricator.service.AccessService;
import com.tbl.lubricator.service.AuditService;
import com.tbl.lubricator.service.HealthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;

@RestController
@RequestMapping("/api/machines")
public class MachineController {
    private static final String[] ANY = {"dashboard", "live", "service", "uptime", "cof", "reports", "alerts", "assets", "install"};
    private final MachineRepo machines;
    private final ReadingRepo readings;
    private final ServiceRepo services;
    private final UserRepo users;
    private final AccessService access;
    private final HealthService health;
    private final AuditService audit;

    public MachineController(MachineRepo machines, ReadingRepo readings, ServiceRepo services, UserRepo users,
                             AccessService access, HealthService health, AuditService audit) {
        this.machines = machines;
        this.readings = readings;
        this.services = services;
        this.users = users;
        this.access = access;
        this.health = health;
        this.audit = audit;
    }

    @GetMapping
    public List<Machine> list(@AuthenticationPrincipal AppUser u, @RequestParam(name = "zone", required = false) String zone,
                              @RequestParam(name = "division", required = false) String division,
                              @RequestParam(name = "section", required = false) String section) {
        access.requireModule(u, ANY);
        return access.visible(u, zone, division, section).stream().sorted(Comparator.comparing((Machine m) -> m.machineCode)).toList();
    }

    @GetMapping("/{id}")
    public Machine one(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id) {
        access.requireModule(u, ANY);
        return access.requireVisible(u, id);
    }

    /** Readings for the charts, thinned to about 300 points. */
    @GetMapping("/{id}/readings")
    public List<Reading> history(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id,
                                 @RequestParam(name = "hours", defaultValue = "24") int hours) {
        access.requireModule(u, "live", "assets", "dashboard", "uptime");
        Machine m = access.requireVisible(u, id);
        List<Reading> all = readings.findByMachineCodeAndTsAfterOrderByTsAsc(
                m.machineCode, Instant.now().minus(Math.max(1, Math.min(hours, 168)), ChronoUnit.HOURS));
        int step = Math.max(1, (int) Math.ceil(all.size() / 300.0));
        List<Reading> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i += step) out.add(all.get(i));
        return out;
    }

    @PostMapping
    public Machine create(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.MachineIn in, HttpServletRequest req) {
        access.requireWrite(u, "assets");
        String code = in.machineCode().trim();
        if (machines.existsByMachineCode(code)) throw new ResponseStatusException(HttpStatus.CONFLICT, "A machine with this ID already exists");
        Machine m = new Machine();
        m.machineCode = code;
        m.createdAt = Instant.now();
        apply(m, in);
        Machine saved = machines.save(m);
        health.refresh(saved.id);
        audit.record(u.username, "MACHINE_CREATED", code, req.getRemoteAddr(), true, null);
        return machines.findById(saved.id).orElse(saved);
    }

    @PutMapping("/{id}")
    public Machine update(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, @Valid @RequestBody Dto.MachineIn in,
                          HttpServletRequest req) {
        access.requireWrite(u, "assets");
        Machine m = access.requireVisible(u, id);
        apply(m, in);
        audit.record(u.username, "MACHINE_UPDATED", m.machineCode, req.getRemoteAddr(), true, null);
        return machines.save(m);
    }

    /**
     * Technician at the site: records the installation with the phone's GPS location and commissions the machine.
     * A technician can only claim a new or pre-registered machine, or re-install one assigned to him or her.
     */
    @PostMapping("/install")
    public Machine install(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.MachineIn in, HttpServletRequest req) {
        access.requireWrite(u, "install");
        if (in.lat() == null || in.lng() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Capture the location before saving");
        String code = in.machineCode().trim();
        Machine m = machines.findByMachineCode(code).orElseGet(Machine::new);
        if (m.id != null && u.role == Role.TECHNICIAN) {
            boolean mine = u.id.equals(m.assignedTechnicianId);
            boolean claimable = m.installedAt == null && m.assignedTechnicianId == null;
            if (!mine && !claimable) {
                audit.record(u.username, "INSTALL_DENIED", code, req.getRemoteAddr(), false, "machine is installed or assigned to someone else");
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This machine is already installed or assigned. Ask the Admin.");
            }
        }
        Instant now = Instant.now();
        if (m.createdAt == null) m.createdAt = now;
        m.machineCode = code;
        apply(m, in);
        m.installedAt = now;
        m.lastServiceAt = now;
        m.commissioningStatus = "COMMISSIONED";
        if (u.role == Role.TECHNICIAN) m.assignedTechnicianId = u.id;
        Machine saved = machines.save(m);
        addRecord(saved, u, "INSTALL", in.notes(), null, null, in.lat(), in.lng(), in.accuracyM());
        health.refresh(saved.id);
        audit.record(u.username, "MACHINE_INSTALLED", code, req.getRemoteAddr(), true, String.format("lat=%.5f lng=%.5f", in.lat(), in.lng()));
        return machines.findById(saved.id).orElse(saved);
    }

    @PostMapping("/{id}/service")
    public ServiceRecord service(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id,
                                 @Valid @RequestBody Dto.ServiceIn in, HttpServletRequest req) {
        access.requireWrite(u, "service", "install");
        Machine m = access.requireVisible(u, id);
        String kind = in.kind().trim().toUpperCase();
        if (!kind.equals("SERVICE") && !kind.equals("REFILL") && !kind.equals("REPLACEMENT")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "kind must be SERVICE, REFILL or REPLACEMENT");
        }
        ServiceRecord rec = addRecord(m, u, kind, in.notes(), in.greaseRefillKg(), in.partsReplaced(), null, null, null);
        m.lastServiceAt = Instant.now();
        machines.save(m);
        health.refresh(m.id);
        audit.record(u.username, "SERVICE_RECORDED", m.machineCode, req.getRemoteAddr(), true, kind);
        return rec;
    }

    @GetMapping("/{id}/service")
    public List<ServiceRecord> serviceHistory(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id) {
        access.requireModule(u, ANY);
        return services.findByMachineIdOrderByCreatedAtDesc(access.requireVisible(u, id).id);
    }

    @PutMapping("/{id}/assign")
    public Machine assign(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, @RequestBody Dto.AssignIn in,
                          HttpServletRequest req) {
        access.requireWrite(u, "assets");
        Machine m = access.requireVisible(u, id);
        if (in.technicianId() == null) {
            m.assignedTechnicianId = null;
        } else {
            AppUser t = users.findById(in.technicianId()).filter(x -> x.role == Role.TECHNICIAN && x.active)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an active technician account"));
            m.assignedTechnicianId = t.id;
        }
        audit.record(u.username, "MACHINE_ASSIGNED", m.machineCode, req.getRemoteAddr(), true,
                in.technicianId() == null ? "unassigned" : "technician id " + in.technicianId());
        return machines.save(m);
    }

    /** Admin only. Creates (or replaces) this machine's secret key. The key is returned once and only its hash is stored. */
    @PostMapping("/{id}/device-key")
    public Dto.DeviceKeyOut newDeviceKey(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, HttpServletRequest req) {
        if (u.role != Role.ADMIN) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the Admin can create device keys");
        Machine m = machines.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Machine not found"));
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        String key = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        m.deviceKeyHash = Hashing.sha256Hex(key);
        machines.save(m);
        audit.record(u.username, "DEVICE_KEY_CREATED", m.machineCode, req.getRemoteAddr(), true, null);
        return new Dto.DeviceKeyOut(key);
    }

    private ServiceRecord addRecord(Machine m, AppUser u, String kind, String notes, Double refillKg, String parts,
                                    Double lat, Double lng, Double acc) {
        ServiceRecord r = new ServiceRecord();
        r.machineId = m.id;
        r.machineCode = m.machineCode;
        r.kind = kind;
        r.notes = notes;
        r.greaseRefillKg = refillKg;
        r.partsReplaced = parts;
        r.lat = lat;
        r.lng = lng;
        r.accuracyM = acc;
        r.byUserId = u.id;
        r.byName = u.fullName;
        r.createdAt = Instant.now();
        return services.save(r);
    }

    private static String t(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Copies only the fields that were sent, so a partial form never wipes existing values. */
    private static void apply(Machine m, Dto.MachineIn in) {
        if (t(in.serialNo()) != null) m.serialNo = t(in.serialNo());
        if (t(in.model()) != null) m.model = t(in.model());
        if (t(in.name()) != null) m.name = t(in.name());
        if (t(in.zone()) != null) m.zone = t(in.zone());
        if (t(in.division()) != null) m.division = t(in.division());
        if (t(in.section()) != null) m.section = t(in.section());
        if (t(in.lineType()) != null) m.lineType = t(in.lineType());
        if (t(in.stationFrom()) != null) m.stationFrom = t(in.stationFrom());
        if (t(in.stationTo()) != null) m.stationTo = t(in.stationTo());
        if (t(in.kmChainage()) != null) m.kmChainage = t(in.kmChainage());
        if (t(in.sseJurisdiction()) != null) m.sseJurisdiction = t(in.sseJurisdiction());
        if (t(in.adenJurisdiction()) != null) m.adenJurisdiction = t(in.adenJurisdiction());
        if (t(in.curveNo()) != null) m.curveNo = t(in.curveNo());
        if (in.curveDegree() != null) m.curveDegree = in.curveDegree();
        if (in.curveLengthM() != null) m.curveLengthM = in.curveLengthM();
        if (t(in.contractCategory()) != null) m.contractCategory = t(in.contractCategory());
        if (in.lat() != null) m.lat = in.lat();
        if (in.lng() != null) m.lng = in.lng();
        if (in.accuracyM() != null) m.accuracyM = in.accuracyM();
        if (t(in.commissioningStatus()) != null) m.commissioningStatus = t(in.commissioningStatus());
        if (in.manufacturingDate() != null) m.manufacturingDate = in.manufacturingDate();
        if (in.warrantyStart() != null) m.warrantyStart = in.warrantyStart();
        if (in.warrantyEnd() != null) m.warrantyEnd = in.warrantyEnd();
        if (t(in.plcSerial()) != null) m.plcSerial = t(in.plcSerial());
        if (t(in.pumpMotorSerial()) != null) m.pumpMotorSerial = t(in.pumpMotorSerial());
        if (t(in.solarPanelDetails()) != null) m.solarPanelDetails = t(in.solarPanelDetails());
        if (t(in.batteryDetails()) != null) m.batteryDetails = t(in.batteryDetails());
        if (t(in.simImei()) != null) m.simImei = t(in.simImei());
        if (t(in.firmwareVersion()) != null) m.firmwareVersion = t(in.firmwareVersion());
        if (t(in.lubricantType()) != null) m.lubricantType = t(in.lubricantType());
        if (t(in.lubricantBatch()) != null) m.lubricantBatch = t(in.lubricantBatch());
    }
}
