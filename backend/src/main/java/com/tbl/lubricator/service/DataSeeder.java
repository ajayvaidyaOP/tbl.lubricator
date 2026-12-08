package com.tbl.lubricator.service;

import com.tbl.lubricator.config.Hashing;
import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.*;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Dev profile only: demo accounts, 36 demo assets, history for the charts. Never runs with SPRING_PROFILES_ACTIVE=prod. */
@Component
@Profile("dev")
public class DataSeeder implements CommandLineRunner {
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final String[] CATEGORIES = {"Pump / Grease System", "PLC / Communication", "Power (Battery / Solar)", "Level / Refill (Grease)", "Door / Safety / Others"};

    private record Seg(String zone, String division, String section, String from, String to,
                       double lat1, double lng1, double lat2, double lng2, int count, int km, String line) {}

    private final UserRepo users;
    private final MachineRepo machines;
    private final ReadingRepo readings;
    private final BreakdownRepo breakdowns;
    private final WorkOrderRepo orders;
    private final SparePartRepo spares;
    private final CofRepo cofRepo;
    private final AlertRepo alerts;
    private final MasterRepo master;
    private final RecipientRepo recipients;
    private final PasswordEncoder encoder;
    private final HealthService health;
    private final CofService cof;
    private final BatteryEstimator battery;
    private final Random rnd = new Random(42);

    public DataSeeder(UserRepo users, MachineRepo machines, ReadingRepo readings, BreakdownRepo breakdowns, WorkOrderRepo orders,
                      SparePartRepo spares, CofRepo cofRepo, AlertRepo alerts, MasterRepo master, RecipientRepo recipients,
                      PasswordEncoder encoder, HealthService health, CofService cof, BatteryEstimator battery) {
        this.users = users;
        this.machines = machines;
        this.readings = readings;
        this.breakdowns = breakdowns;
        this.orders = orders;
        this.spares = spares;
        this.cofRepo = cofRepo;
        this.alerts = alerts;
        this.master = master;
        this.recipients = recipients;
        this.encoder = encoder;
        this.health = health;
        this.cof = cof;
        this.battery = battery;
    }

    @Override
    public void run(String... args) {
        if (users.count() > 0) return;
        Map<String, AppUser> u = seedUsers();
        List<Machine> ms = seedMachines(u.get("tech1"), u.get("tech2"));
        seedMaster();
        seedReadings(ms);
        seedWorkOrders(ms, u);
        seedBreakdownHistory(ms);
        seedCof(ms);
        seedAlertHistory(ms);
        seedSpares();
        seedRecipients();
        for (Machine m : machines.findAll()) health.refresh(m.id);
    }

    /* ---------------- users ---------------- */
    private Map<String, AppUser> seedUsers() {
        Map<String, AppUser> m = new LinkedHashMap<>();
        m.put("admin", user("admin", "admin123", "Harish Sawardekar", Role.ADMIN, "TBL-EMP-001", "Administrator", null, null));
        m.put("ops1", user("ops1", "ops123", "Operations Manager", Role.OPERATIONS, "TBL-EMP-002", "Operations", null, null));
        m.put("maint1", user("maint1", "maint123", "Service Engineer", Role.MAINTENANCE, "TBL-EMP-003", "Maintenance", null, null));
        m.put("sup1", user("sup1", "sup123", "Field Supervisor", Role.SUPERVISOR, "TBL-EMP-004", "Supervisor", null, null));
        m.put("tech1", user("tech1", "tech123", "Rahul Deshmukh", Role.TECHNICIAN, "TBL-INS-017", "Field Technician", null, null));
        m.put("tech2", user("tech2", "tech456", "Amit Jadhav", Role.TECHNICIAN, "TBL-INS-021", "Field Technician", null, null));
        m.put("den1", user("den1", "den123", "DEN Mumbai", Role.RAILWAY, "CR-DEN-01", "DEN", "Mumbai Division", null));
        m.put("aden1", user("aden1", "aden123", "ADEN Pune", Role.RAILWAY, "CR-ADEN-04", "ADEN", "Pune Division", "Lonavala - Pune"));
        m.put("sse1", user("sse1", "sse123", "SSE (P.Way) Pune", Role.RAILWAY, "CR-SSE-11", "SSE (P.Way)", "Pune Division", "Pune - Daund"));
        m.put("viewer1", user("viewer1", "view123", "Read Only Viewer", Role.VIEWER, "TBL-EMP-009", "Viewer", null, null));
        return m;
    }

    private AppUser user(String username, String pw, String name, Role role, String emp, String desig, String div, String sec) {
        AppUser a = new AppUser();
        a.username = username;
        a.passwordHash = encoder.encode(pw);
        a.fullName = name;
        a.role = role;
        a.employeeId = emp;
        a.designation = desig;
        a.phone = "+91 90000 0" + String.format("%04d", users.count() + 1);
        a.scopeDivision = div;
        a.scopeSection = sec;
        a.passwordChangedAt = Instant.now();
        a.lastLoginAt = Instant.now().minus(rnd.nextInt(20), ChronoUnit.DAYS);
        return users.save(a);
    }

    /* ---------------- assets ---------------- */
    private List<Machine> seedMachines(AppUser tech1, AppUser tech2) {
        List<Seg> segs = List.of(
                new Seg("Central Railway", "Mumbai Division", "Thane - Kalyan", "Thane", "Kalyan", 19.1860, 72.9750, 19.2350, 73.1290, 4, 34, "UP"),
                new Seg("Central Railway", "Mumbai Division", "Kalyan - Karjat", "Kalyan", "Karjat", 19.2350, 73.1290, 18.9100, 73.3250, 6, 54, "UP"),
                new Seg("Central Railway", "Mumbai Division", "Karjat - Khopoli", "Karjat", "Khopoli", 18.9100, 73.3250, 18.7850, 73.3450, 3, 80, "UP"),
                new Seg("Central Railway", "Pune Division", "Lonavala - Pune", "Lonavala", "Pune", 18.7500, 73.4070, 18.5289, 73.8744, 8, 128, "UP"),
                new Seg("Central Railway", "Pune Division", "Pune - Daund", "Pune", "Daund", 18.5289, 73.8744, 18.4650, 74.5840, 6, 164, "DOWN"),
                new Seg("Central Railway", "Solapur Division", "Solapur - Hotgi", "Solapur", "Hotgi", 17.6599, 75.9064, 17.5600, 75.9500, 3, 280, "UP"),
                new Seg("Western Railway", "Vadodara Division", "Vadodara - Anand", "Vadodara", "Anand", 22.3072, 73.1812, 22.5645, 72.9289, 4, 5, "UP"),
                new Seg("Western Railway", "Mumbai Central Division", "Vasai Road - Virar", "Vasai Road", "Virar", 19.3900, 72.8330, 19.4550, 72.8110, 2, 60, "DOWN"));
        Instant now = Instant.now();
        LocalDate today = LocalDate.now(IST);
        List<Machine> out = new ArrayList<>();
        int i = 0;
        for (Seg s : segs) {
            for (int k = 0; k < s.count(); k++) {
                i++;
                double t = (k + 0.5) / s.count();
                Machine m = new Machine();
                m.machineCode = String.format("TBL-ZEN-%03d", i);
                m.serialNo = String.format("TBL%05d", 10000 + i);
                m.model = "TBL-ZEN-01";
                m.zone = s.zone();
                m.division = s.division();
                m.section = s.section();
                m.lineType = s.line();
                m.stationFrom = s.from();
                m.stationTo = s.to();
                m.kmChainage = "Km " + (s.km() + k * 2 + rnd.nextInt(2)) + "/" + (100 + rnd.nextInt(850));
                m.curveNo = "C-" + (140 + i);
                m.curveDegree = 2.5 + Math.round(rnd.nextDouble() * 5) / 2.0;
                m.curveLengthM = (double) (300 + rnd.nextInt(350));
                m.name = "Curve " + m.curveNo + " " + s.from();
                m.sseJurisdiction = "SSE (P.Way) - " + s.from();
                m.adenJurisdiction = "ADEN/" + s.from();
                m.contractCategory = i % 2 == 0 ? "1 Km carry down" : "2 Km carry down";
                m.lat = Math.round((s.lat1() + t * (s.lat2() - s.lat1()) + (rnd.nextDouble() - 0.5) * 0.006) * 1e5) / 1e5;
                m.lng = Math.round((s.lng1() + t * (s.lng2() - s.lng1()) + (rnd.nextDouble() - 0.5) * 0.006) * 1e5) / 1e5;
                m.accuracyM = 4.0;
                m.commissioningStatus = "COMMISSIONED";
                m.installedAt = now.minus(90 + rnd.nextInt(300), ChronoUnit.DAYS);
                LocalDate inst = m.installedAt.atZone(IST).toLocalDate();
                m.manufacturingDate = inst.minusDays(45);
                m.warrantyStart = inst;
                m.warrantyEnd = inst.plusYears(2);
                m.plcSerial = "GENIE-PRO-" + (7000 + i);
                m.pumpMotorSerial = "NBLDC-" + (2600 + i);
                m.solarPanelDetails = "100 W mono PERC panel";
                m.batteryDetails = "AMPMAX LiFePO4 12.8 V 30 Ah (384 Wh)";
                m.simImei = String.format("35%013d", 100000000000L + i * 7919L);
                m.firmwareVersion = "v1.3.2";
                m.lubricantType = "EP-2 rail grease";
                m.lubricantBatch = "LB-2026-" + String.format("%03d", 10 + i % 7);
                m.createdAt = m.installedAt;
                m.lastServiceAt = now.minus(i % 9 == 0 ? 100 + rnd.nextInt(30) : 5 + rnd.nextInt(75), ChronoUnit.DAYS);
                m.assignedTechnicianId = i <= 12 ? tech1.id : i <= 24 ? tech2.id : null;
                m.simulated = true;
                m.underService = i == 7;
                double v = i == 6 ? 12.6 : 12.95 + rnd.nextDouble() * 0.4;
                m.batteryV = Math.round(v * 100) / 100.0;
                m.batteryPct = Math.round(battery.fromRestingVoltage(v) * 10) / 10.0;
                m.solarA = Math.round((2.0 + rnd.nextDouble() * 1.4) * 10) / 10.0;
                m.tempC = i == 20 ? 57.0 : Math.round((30 + rnd.nextDouble() * 8) * 10) / 10.0;
                m.greasePct = i == 6 ? 11.0 : Math.round((30 + rnd.nextDouble() * 65) * 10) / 10.0;
                m.charging = false;
                m.door1 = false; m.door2 = false; m.door3 = false; m.pumpOn = false;
                long wheels = 900 + rnd.nextInt(9000);
                m.wheelCount = i == 12 ? 1500L : wheels;
                m.pumpRuns = i == 12 ? 2L : wheels / 300;
                m.wheelBase = Math.max(0, m.wheelCount - rnd.nextInt(600));
                m.wheelBaseDate = today;
                m.signalDbm = -70 - rnd.nextInt(25);
                m.lastSeen = i == 5 ? now.minus(2, ChronoUnit.HOURS) : now;
                if (i == 1) m.deviceKeyHash = Hashing.sha256Hex("dev-device-key-tbl-zen-001");   // dev only
                out.add(machines.save(m));
            }
        }
        return out;
    }

    private void seedMaster() {
        Map<String, MasterItem> seen = new HashMap<>();
        for (Machine m : machines.findAll()) {
            MasterItem z = ensure(seen, "ZONE", m.zone, null);
            MasterItem d = ensure(seen, "DIVISION", m.division, z.id);
            ensure(seen, "SECTION", m.section, d.id);
            ensure(seen, "STATION", m.stationFrom, null);
            ensure(seen, "STATION", m.stationTo, null);
        }
    }

    private MasterItem ensure(Map<String, MasterItem> seen, String type, String name, Long parent) {
        String key = type + "|" + name + "|" + parent;
        return seen.computeIfAbsent(key, k -> {
            MasterItem mi = new MasterItem();
            mi.type = type;
            mi.name = name;
            mi.parentId = parent;
            return master.save(mi);
        });
    }

    /* ---------------- history ---------------- */
    private void seedReadings(List<Machine> ms) {
        Instant now = Instant.now();
        for (Machine m : ms) {
            List<Reading> batch = new ArrayList<>();
            for (int k = 48; k >= 1; k--) {
                if (m.machineCode.equals("TBL-ZEN-005") && k < 5) continue;   // silent for the last 2 hours
                Instant ts = now.minus(k * 30L, ChronoUnit.MINUTES);
                int hour = ts.atZone(IST).getHour();
                boolean sun = hour >= 9 && hour < 16;
                Reading r = new Reading();
                r.machineCode = m.machineCode;
                r.ts = ts;
                double rest = Math.min(13.3, m.batteryV);
                r.batteryV = Math.round((rest + (sun ? 0.9 : 0) + (rnd.nextDouble() - 0.5) * 0.05) * 100) / 100.0;
                r.batteryPct = m.batteryPct;
                r.solarA = sun ? Math.round((2.2 + rnd.nextDouble() * 1.2) * 10) / 10.0 : 0.0;
                r.tempC = Math.round((30 + (sun ? 9 : 0) + rnd.nextDouble() * 3) * 10) / 10.0;
                r.greasePct = Math.min(100.0, Math.round((m.greasePct + k * 0.02) * 10) / 10.0);
                r.charging = sun;
                r.pumpOn = false;
                r.door1 = false; r.door2 = false; r.door3 = false;
                r.wheelCount = Math.max(0, m.wheelCount - k * 18L);
                r.pumpRuns = Math.max(0, m.pumpRuns - k / 16L);
                r.signalDbm = -70 - rnd.nextInt(25);
                batch.add(r);
            }
            readings.saveAll(batch);
        }
    }

    private void seedWorkOrders(List<Machine> ms, Map<String, AppUser> u) {
        Instant now = Instant.now();
        LocalDate today = LocalDate.now(IST);
        String[] types = {"PM", "LUBRICANT_REFILL", "BATTERY_CHECK", "SOLAR_CHECK", "PUMP_SERVICE", "PLC_IOT_CHECK", "GENERAL_INSPECTION", "COF_VERIFICATION"};
        String[] issues = {"Preventive maintenance as per schedule", "Lubricant refill", "Battery health check", "Solar output check", "Pump and applicator service",
                "PLC / IoT health check", "General inspection and cleaning", "CoF verification after maintenance"};
        AppUser[] crew = {u.get("tech1"), u.get("tech2"), u.get("maint1")};
        for (int j = 0; j < 26; j++) {
            Machine m = ms.get(rnd.nextInt(ms.size()));
            int t = rnd.nextInt(types.length);
            WorkOrder w = new WorkOrder();
            w.woNo = String.format("WO-%04d", j + 1);
            w.machineId = m.id;
            w.machineCode = m.machineCode;
            w.type = types[t];
            w.issue = issues[t];
            w.priority = Priority.values()[rnd.nextInt(3)];
            AppUser a = crew[j % 3];
            w.assignedToId = a.id;
            w.assignedToName = a.fullName;
            w.createdBy = "Operations Manager";
            if (j < 14) {   // completed in the past months, so the trend chart has bars
                Instant done = now.minus(3 + rnd.nextInt(200), ChronoUnit.DAYS);
                w.status = "COMPLETED";
                w.createdAt = done.minus(4, ChronoUnit.DAYS);
                w.startedAt = done.minus(1, ChronoUnit.DAYS);
                w.completedAt = done;
                w.dueDate = done.atZone(IST).toLocalDate();
                if (j % 4 == 0) { w.type = "CORRECTIVE"; w.issue = "Pump low flow / corrective repair"; }
            } else if (j < 22) {   // open, due in the coming weeks (two overdue)
                w.status = "OPEN";
                w.createdAt = now.minus(rnd.nextInt(6), ChronoUnit.DAYS);
                w.dueDate = j < 16 ? today.minusDays(1 + rnd.nextInt(3)) : today.plusDays(rnd.nextInt(28));
            } else {
                w.status = "OPEN";
                w.type = "CORRECTIVE";
                w.issue = j % 2 == 0 ? "Pump low flow" : "Low battery";
                w.priority = Priority.HIGH;
                w.createdAt = now.minus(1 + rnd.nextInt(2), ChronoUnit.DAYS);
                w.dueDate = today.plusDays(rnd.nextInt(3));
            }
            orders.save(w);
        }
        Machine under = ms.get(6);   // TBL-ZEN-007 is under service
        WorkOrder w = new WorkOrder();
        w.woNo = "WO-0027";
        w.machineId = under.id;
        w.machineCode = under.machineCode;
        w.type = "PUMP_SERVICE";
        w.issue = "Pump and applicator service in progress";
        w.priority = Priority.MEDIUM;
        w.status = "IN_PROGRESS";
        w.assignedToId = u.get("tech1").id;
        w.assignedToName = u.get("tech1").fullName;
        w.createdBy = "Operations Manager";
        w.createdAt = now.minus(1, ChronoUnit.DAYS);
        w.startedAt = now.minus(3, ChronoUnit.HOURS);
        w.dueDate = today;
        orders.save(w);
    }

    private void seedBreakdownHistory(List<Machine> ms) {
        Instant now = Instant.now();
        for (int n = 0; n < 40; n++) {
            Machine m = ms.get(rnd.nextInt(ms.size()));
            Instant start = now.minus(6 + rnd.nextInt(200 * 24), ChronoUnit.HOURS);
            Breakdown b = new Breakdown();
            b.machineId = m.id;
            b.machineCode = m.machineCode;
            b.category = CATEGORIES[rnd.nextInt(4)];
            b.description = b.category.startsWith("Pump") ? "Pump not running, no grease flow" : b.category.startsWith("PLC") ? "PLC no communication"
                    : b.category.startsWith("Power") ? "Battery low, solar not charging" : "Grease level critically low";
            b.priority = Priority.HIGH;
            b.startAt = start;
            b.endAt = start.plus(2 + rnd.nextInt(10), ChronoUnit.HOURS);
            b.status = "RESOLVED";
            b.auto = true;
            b.raisedBy = "System";
            b.resolvedBy = "Rahul Deshmukh";
            b.resolution = "Fault corrected and tested";
            breakdowns.save(b);
        }
    }

    private void seedCof(List<Machine> ms) {
        Instant now = Instant.now();
        List<CofInspection> made = new ArrayList<>();
        for (int n = 0; n < 60; n++) {
            Machine m = ms.get(rnd.nextInt(ms.size()));
            CofInspection c = new CofInspection();
            c.machineId = m.id;
            c.machineCode = m.machineCode;
            c.inspectionType = n % 9 == 0 ? "POST_MAINTENANCE" : "ROUTINE";
            c.inspectionAt = now.minus(rnd.nextInt(38 * 24), ChronoUnit.HOURS).minus(rnd.nextInt(60), ChronoUnit.MINUTES);
            c.inspectorName = n % 2 == 0 ? "Rahul Deshmukh" : "Amit Jadhav";
            c.inspectorEmpId = n % 2 == 0 ? "TBL-INS-017" : "TBL-INS-021";
            c.lat = m.lat; c.lng = m.lng; c.accuracyM = 4.0;
            c.zone = m.zone; c.division = m.division; c.section = m.section; c.lineType = m.lineType;
            c.stationFrom = m.stationFrom; c.stationTo = m.stationTo; c.kmChainage = m.kmChainage;
            c.sseJurisdiction = m.sseJurisdiction; c.adenJurisdiction = m.adenJurisdiction;
            c.curveNo = m.curveNo; c.curveDegree = m.curveDegree; c.curveLengthM = m.curveLengthM;
            c.p1Left = r2(0.38 + rnd.nextDouble() * 0.2); c.p1Right = r2(0.38 + rnd.nextDouble() * 0.2);
            c.p2Left = r2(0.24 + rnd.nextDouble() * 0.14); c.p2Right = r2(0.24 + rnd.nextDouble() * 0.14);
            double r = rnd.nextDouble();
            double after = r < 0.88 ? 0.14 + rnd.nextDouble() * 0.10 : r < 0.96 ? 0.26 + rnd.nextDouble() * 0.04 : 0.31 + rnd.nextDouble() * 0.07;
            c.p3Left = r2(after); c.p3Right = r2(after + (rnd.nextDouble() - 0.5) * 0.02);
            c.ambientTempC = (double) (28 + rnd.nextInt(9));
            c.weather = "DRY";
            c.remarks = "CoF measured with the approved tribometer. Lubricator working satisfactorily.";
            c.createdAt = c.inspectionAt.plus(20, ChronoUnit.MINUTES);
            long ageDays = ChronoUnit.DAYS.between(c.inspectionAt, now);
            if (ageDays > 4) {
                c.status = "APPROVED";
                c.reviewedBy = "SSE (P.Way) Pune"; c.reviewedAt = c.inspectionAt.plus(5, ChronoUnit.HOURS); c.reviewerDesignation = "SSE (P.Way)";
                c.approvedBy = "ADEN Pune"; c.approvedAt = c.inspectionAt.plus(9, ChronoUnit.HOURS); c.approverDesignation = "ADEN";
            } else if (ageDays > 1) {
                c.status = "REVIEWED";
                c.reviewedBy = "SSE (P.Way) Pune"; c.reviewedAt = c.inspectionAt.plus(5, ChronoUnit.HOURS); c.reviewerDesignation = "SSE (P.Way)";
            } else {
                c.status = "LOGGED";
            }
            cof.compute(c);
            made.add(c);
        }
        made.sort(Comparator.comparing(c -> c.inspectionAt));
        for (CofInspection c : made) {
            c.reportNo = cof.nextReportNo(c.zone, c.inspectionAt.atZone(IST).getYear());
            cofRepo.save(c);
        }
        for (CofInspection c : made) cof.applyToMachine(c);
    }

    private static double r2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private void seedAlertHistory(List<Machine> ms) {
        Instant now = Instant.now();
        AlertType[] pool = {AlertType.GREASE_LOW, AlertType.POWER_LOW, AlertType.DOOR_OPEN, AlertType.LUBRICATOR_FAILURE, AlertType.COMM_LOSS,
                AlertType.SOLAR_LOW, AlertType.TEMP_HIGH, AlertType.PUMP_WARN, AlertType.COMM_DELAY, AlertType.GREASE_EMPTY};
        for (int n = 0; n < 90; n++) {
            Machine m = ms.get(rnd.nextInt(ms.size()));
            AlertType t = pool[rnd.nextInt(pool.length)];
            AlertEvent a = new AlertEvent();
            a.machineId = m.id;
            a.machineCode = m.machineCode;
            a.type = t;
            a.severity = t.severity;
            a.priority = n % 7 == 0 ? Priority.HIGH : t.priority;
            a.category = t.category;
            a.message = t.label + " at " + m.kmChainage;
            a.createdAt = now.minus(2 + rnd.nextInt(38 * 24), ChronoUnit.HOURS);
            a.resolvedAt = a.createdAt.plus(10 + rnd.nextInt(400), ChronoUnit.MINUTES);
            if (n % 25 == 0) { a.acknowledgedAt = a.createdAt.plus(5, ChronoUnit.MINUTES); a.acknowledgedBy = "Operations Manager"; }
            alerts.save(a);
        }
    }

    private void seedSpares() {
        Object[][] rows = {
                {"SP-001", "BLDC pump motor", "pcs", 4, 2, "Pune store"}, {"SP-002", "Applicator nozzle", "pcs", 12, 6, "Pune store"},
                {"SP-003", "LiFePO4 battery 12.8 V 30 Ah", "pcs", 3, 3, "Pune store"}, {"SP-004", "Solar charge controller", "pcs", 5, 2, "Mumbai store"},
                {"SP-005", "Genie Pro controller", "pcs", 2, 2, "Mumbai store"}, {"SP-006", "RUT200 4G router", "pcs", 6, 3, "Pune store"},
                {"SP-007", "Grease level sensor", "pcs", 8, 4, "Pune store"}, {"SP-008", "Wheel sensor", "pcs", 10, 5, "Mumbai store"}};
        for (Object[] r : rows) {
            SparePart s = new SparePart();
            s.partNo = (String) r[0];
            s.name = (String) r[1];
            s.unit = (String) r[2];
            s.qty = (Integer) r[3];
            s.minQty = (Integer) r[4];
            s.location = (String) r[5];
            spares.save(s);
        }
    }

    private void seedRecipients() {
        String[][] rows = {{"email", "Operations Desk", "ops.desk@example.com"}, {"email", "Control Room", "control.room@example.com"},
                {"email", "TBL Service", "service@example.com"}, {"whatsapp", "On-call Engineer", "+91 90000 10001"},
                {"whatsapp", "Supervisor", "+91 90000 10002"}, {"sms", "On-call Engineer", "+91 90000 10001"}, {"sms", "Duty Officer", "+91 90000 10003"}};
        for (String[] r : rows) {
            NotificationRecipient n = new NotificationRecipient();
            n.channel = r[0];
            n.name = r[1];
            n.contact = r[2];
            recipients.save(n);
        }
    }
}
