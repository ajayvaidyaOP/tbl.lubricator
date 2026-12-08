package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.*;
import com.tbl.lubricator.repo.CofRepo;
import com.tbl.lubricator.repo.FileRepo;
import com.tbl.lubricator.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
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

/** CoF Inspections: the 24-field checklist, Rev. 7 compliance, and the Logged -> Reviewed -> Approved workflow. */
@RestController
@RequestMapping("/api/cof")
public class CofController {
    private final CofRepo repo;
    private final FileRepo files;
    private final CofService cof;
    private final AccessService access;
    private final SettingsService settings;
    private final AuditService audit;

    public CofController(CofRepo repo, FileRepo files, CofService cof, AccessService access, SettingsService settings, AuditService audit) {
        this.repo = repo;
        this.files = files;
        this.cof = cof;
        this.access = access;
        this.settings = settings;
        this.audit = audit;
    }

    private List<CofInspection> visibleInspections(List<Machine> ms) {
        Set<Long> ids = ms.stream().map(m -> m.id).collect(Collectors.toSet());
        return repo.findAllByOrderByInspectionAtDesc().stream().filter(c -> ids.contains(c.machineId)).toList();
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(@AuthenticationPrincipal AppUser u, @RequestParam(name = "zone", required = false) String zone,
                                       @RequestParam(name = "division", required = false) String division,
                                       @RequestParam(name = "section", required = false) String section,
                                       @RequestParam(name = "from", required = false) String from, @RequestParam(name = "to", required = false) String to) {
        access.requireModule(u, "cof", "reports");
        List<Machine> ms = access.visible(u, zone, division, section);
        Instant[] p = Analytics.period(from, to, 40);
        List<CofInspection> all = visibleInspections(ms).stream().filter(c -> !c.inspectionAt.isBefore(p[0]) && c.inspectionAt.isBefore(p[1])).toList();
        long ok = all.stream().filter(c -> "COMPLIANT".equals(c.result)).count();
        long marg = all.stream().filter(c -> "MARGINAL".equals(c.result)).count();
        long bad = all.stream().filter(c -> "NON_COMPLIANT".equals(c.result)).count();
        Instant now = Instant.now();
        Instant soon = now.plus(settings.intv("cof.dueSoonDays"), ChronoUnit.DAYS);
        long due = ms.stream().filter(m -> m.lastCofAt == null || m.lastCofAt.plus(settings.intv("cof.intervalDays"), ChronoUnit.DAYS).isBefore(soon)).count();

        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            Instant we = p[1].minus(i * 7L, ChronoUnit.DAYS), ws = we.minus(7, ChronoUnit.DAYS);
            List<CofInspection> w = all.stream().filter(c -> !c.inspectionAt.isBefore(ws) && c.inspectionAt.isBefore(we)).toList();
            trend.add(map("label", ws.atZone(Analytics.IST).format(DateTimeFormatter.ofPattern("dd MMM")),
                    "before", Analytics.round1(w.stream().filter(c -> c.cofBefore != null).mapToDouble(c -> c.cofBefore).average().orElse(0) * 100) / 100.0,
                    "after", Analytics.round1(w.stream().filter(c -> c.cofAfter != null).mapToDouble(c -> c.cofAfter).average().orElse(0) * 100) / 100.0));
        }
        double avgAfter = all.stream().filter(c -> c.cofAfter != null).mapToDouble(c -> c.cofAfter).average().orElse(0);
        List<Map<String, Object>> points = ms.stream().filter(m -> m.lat != null && m.lng != null)
                .map(m -> map("id", m.id, "machineCode", m.machineCode, "lat", m.lat, "lng", m.lng, "result", m.lastCofResult, "value", m.lastCofValue,
                        "due", m.lastCofAt == null || m.lastCofAt.plus(settings.intv("cof.intervalDays"), ChronoUnit.DAYS).isBefore(soon))).toList();
        return map("totalAssets", ms.size(), "inspections", all.size(), "compliant", ok, "marginal", marg, "nonCompliant", bad,
                "compliantPct", all.isEmpty() ? 0 : Analytics.round1(100.0 * ok / all.size()),
                "marginalPct", all.isEmpty() ? 0 : Analytics.round1(100.0 * marg / all.size()),
                "nonCompliantPct", all.isEmpty() ? 0 : Analytics.round1(100.0 * bad / all.size()),
                "nextDue", due, "avgAfter", Math.round(avgAfter * 1000) / 1000.0, "trend", trend, "points", points,
                "compliantMax", settings.dbl("cof.compliantMax"), "marginalMax", settings.dbl("cof.marginalMax"),
                "minPhotos", settings.intv("cof.minPhotos"));
    }

    @GetMapping
    public List<CofInspection> list(@AuthenticationPrincipal AppUser u, @RequestParam(name = "zone", required = false) String zone,
                                    @RequestParam(name = "division", required = false) String division,
                                    @RequestParam(name = "section", required = false) String section,
                                    @RequestParam(name = "from", required = false) String from, @RequestParam(name = "to", required = false) String to,
                                    @RequestParam(name = "result", required = false) String result,
                                    @RequestParam(name = "status", required = false) String status,
                                    @RequestParam(name = "search", required = false) String search) {
        access.requireModule(u, "cof", "reports");
        Instant[] p = Analytics.period(from, to, 400);
        String q = search == null ? "" : search.trim().toLowerCase();
        return visibleInspections(access.visible(u, zone, division, section)).stream()
                .filter(c -> !c.inspectionAt.isBefore(p[0]) && c.inspectionAt.isBefore(p[1]))
                .filter(c -> result == null || result.isBlank() || result.equals(c.result))
                .filter(c -> status == null || status.isBlank() || status.equals(c.status))
                .filter(c -> q.isEmpty() || c.reportNo.toLowerCase().contains(q) || c.machineCode.toLowerCase().contains(q))
                .limit(500).toList();
    }

    @GetMapping("/{id}")
    public Map<String, Object> one(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id) {
        access.requireModule(u, "cof", "reports");
        CofInspection c = repo.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inspection not found"));
        access.requireVisible(u, c.machineId);
        return map("inspection", c, "files", files.findByRefTypeAndRefId("COF", c.id),
                "compliantMax", settings.dbl("cof.compliantMax"), "marginalMax", settings.dbl("cof.marginalMax"));
    }

    @PostMapping
    public CofInspection create(@AuthenticationPrincipal AppUser u, @Valid @RequestBody Dto.CofIn in, HttpServletRequest req) {
        access.requireWrite(u, "cof");
        Machine m = access.requireVisible(u, in.machineId());
        if ((in.p1Left() == null && in.p1Right() == null) || (in.p3Left() == null && in.p3Right() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the CoF before lubrication (dry rail) and after lubrication");
        }
        List<StoredFile> photos = new ArrayList<>();
        if (in.fileIds() != null) {
            for (Long fid : in.fileIds()) {
                StoredFile f = files.findById(fid).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "A photo is missing. Upload it again."));
                if (f.refType != null || !u.fullName.equals(f.uploadedBy)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid file");
                photos.add(f);
            }
        }
        long photoCount = photos.stream().filter(f -> "PHOTO".equals(f.kind)).count();
        if (photoCount < settings.intv("cof.minPhotos")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Attach at least " + settings.intv("cof.minPhotos") + " photos (rail and applicator)");
        }
        String type = in.inspectionType().trim().toUpperCase();
        if (!Set.of("ROUTINE", "POST_MAINTENANCE", "COMPLAINT").contains(type)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown inspection type");
        String weather = in.weather().trim().toUpperCase();
        if (!Set.of("DRY", "WET", "RAIN", "OTHER").contains(weather)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown weather condition");

        Instant now = Instant.now();
        CofInspection c = new CofInspection();
        c.machineId = m.id;
        c.machineCode = m.machineCode;
        c.inspectionType = type;
        c.inspectionAt = in.inspectionAt() != null && !in.inspectionAt().isAfter(now.plus(5, ChronoUnit.MINUTES)) ? in.inspectionAt() : now;
        c.inspectorName = in.inspectorName().trim();
        c.inspectorEmpId = in.inspectorEmpId().trim();
        c.inspectorUserId = u.id;
        c.lat = in.lat();
        c.lng = in.lng();
        c.accuracyM = in.accuracyM();
        c.zone = m.zone; c.division = m.division; c.section = m.section; c.lineType = m.lineType;
        c.stationFrom = m.stationFrom; c.stationTo = m.stationTo; c.kmChainage = m.kmChainage;
        c.sseJurisdiction = m.sseJurisdiction; c.adenJurisdiction = m.adenJurisdiction;
        c.curveNo = m.curveNo; c.curveDegree = m.curveDegree; c.curveLengthM = m.curveLengthM;
        c.p1Left = in.p1Left(); c.p1Right = in.p1Right(); c.p2Left = in.p2Left(); c.p2Right = in.p2Right();
        c.p3Left = in.p3Left(); c.p3Right = in.p3Right();
        c.ambientTempC = in.ambientTempC();
        c.weather = weather;
        c.remarks = in.remarks() == null || in.remarks().isBlank() ? null : in.remarks().trim();
        c.createdAt = now;
        c.status = "LOGGED";
        cof.compute(c);
        c.reportNo = cof.nextReportNo(m.zone, c.inspectionAt.atZone(Analytics.IST).getYear());
        c = repo.save(c);
        for (StoredFile f : photos) {
            f.refType = "COF";
            f.refId = c.id;
            f.machineId = m.id;
            files.save(f);
        }
        cof.applyToMachine(c);
        audit.record(u.username, "COF_LOGGED", c.reportNo, req.getRemoteAddr(), true, c.machineCode + " " + c.result);
        return c;
    }

    @PostMapping("/{id}/review")
    public CofInspection review(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, HttpServletRequest req) {
        access.requireModule(u, "cof");
        CofInspection c = repo.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inspection not found"));
        access.requireVisible(u, c.machineId);
        if (!"LOGGED".equals(c.status)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This inspection is already reviewed");
        boolean allowed = u.role == Role.ADMIN || u.role == Role.OPERATIONS || u.role == Role.SUPERVISOR || u.role == Role.RAILWAY;
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your login type cannot review inspections");
        c.status = "REVIEWED";
        c.reviewedBy = u.fullName;
        c.reviewedAt = Instant.now();
        c.reviewerDesignation = u.designation;
        audit.record(u.username, "COF_REVIEWED", c.reportNo, req.getRemoteAddr(), true, null);
        return repo.save(c);
    }

    @PostMapping("/{id}/approve")
    public CofInspection approve(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id, HttpServletRequest req) {
        access.requireModule(u, "cof");
        CofInspection c = repo.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inspection not found"));
        access.requireVisible(u, c.machineId);
        if (!"REVIEWED".equals(c.status)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The inspection must be reviewed first");
        boolean denOrAden = u.role == Role.RAILWAY && u.designation != null && u.designation.toUpperCase().contains("DEN");
        if (u.role != Role.ADMIN && !denOrAden) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only DEN / ADEN (or the Admin) can approve");
        c.status = "APPROVED";
        c.approvedBy = u.fullName;
        c.approvedAt = Instant.now();
        c.approverDesignation = u.designation;
        audit.record(u.username, "COF_APPROVED", c.reportNo, req.getRemoteAddr(), true, null);
        return repo.save(c);
    }
}
