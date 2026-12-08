package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.domain.Machine;
import com.tbl.lubricator.domain.Role;
import com.tbl.lubricator.domain.StoredFile;
import com.tbl.lubricator.repo.FileRepo;
import com.tbl.lubricator.repo.MachineRepo;
import com.tbl.lubricator.service.AccessService;
import com.tbl.lubricator.service.FileService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/** Upload and download of photos, videos and documents. Every download is checked against the viewer's jurisdiction. */
@RestController
@RequestMapping("/api/files")
public class FileController {
    private final FileService fileService;
    private final FileRepo files;
    private final MachineRepo machines;
    private final AccessService access;

    public FileController(FileService fileService, FileRepo files, MachineRepo machines, AccessService access) {
        this.fileService = fileService;
        this.files = files;
        this.machines = machines;
        this.access = access;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public StoredFile upload(@AuthenticationPrincipal AppUser u, @RequestParam("file") MultipartFile file,
                             @RequestParam(name = "kind", defaultValue = "PHOTO") String kind,
                             @RequestParam(name = "machineId", required = false) Long machineId,
                             @RequestParam(name = "docType", required = false) String docType,
                             @RequestParam(name = "caption", required = false) String caption,
                             @RequestParam(name = "lat", required = false) Double lat,
                             @RequestParam(name = "lng", required = false) Double lng) throws IOException {
        access.requireWrite(u, "cof", "assets", "uptime", "install", "service");
        if (machineId != null) access.requireVisible(u, machineId);
        if (kind.equalsIgnoreCase("DOC")) access.requireWrite(u, "assets", "service");
        return fileService.store(file, kind, u, machineId, null, null, docType, caption, lat, lng);
    }

    @GetMapping
    public List<StoredFile> list(@AuthenticationPrincipal AppUser u, @RequestParam(name = "machineId", required = false) Long machineId,
                                 @RequestParam(name = "refType", required = false) String refType,
                                 @RequestParam(name = "refId", required = false) Long refId,
                                 @RequestParam(name = "kind", required = false) String kind) {
        access.requireModule(u, "cof", "assets", "uptime", "service", "live", "install");
        if (machineId != null) {
            access.requireVisible(u, machineId);
            return files.findByMachineIdAndKindOrderByUploadedAtDesc(machineId, kind == null ? "DOC" : kind.toUpperCase());
        }
        if (refType != null && refId != null) {
            return files.findByRefTypeAndRefId(refType, refId).stream().filter(f -> visible(u, f)).toList();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give machineId or refType with refId");
    }

    @GetMapping("/{id}")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal AppUser u, @PathVariable("id") Long id) {
        StoredFile s = files.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found"));
        if (!visible(u, s)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(s.contentType))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + s.fileName.replace("\"", "") + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .body(fileService.load(s));
    }

    private boolean visible(AppUser u, StoredFile s) {
        if (s.machineId != null) {
            Machine m = machines.findById(s.machineId).orElse(null);
            return m != null && access.canSee(u, m);
        }
        return (u.fullName != null && u.fullName.equals(s.uploadedBy)) || u.role == Role.ADMIN;
    }
}
