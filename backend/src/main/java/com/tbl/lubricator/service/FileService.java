package com.tbl.lubricator.service;

import com.tbl.lubricator.config.AppProperties;
import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.domain.StoredFile;
import com.tbl.lubricator.repo.FileRepo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Stores uploaded photos, videos and documents outside the web root under a random name.
 * The file type is decided by the first bytes of the file, never by the name or the type the browser claims.
 */
@Service
public class FileService {
    private static final Logger log = LoggerFactory.getLogger(FileService.class);
    private static final long MAX_IMAGE_OR_DOC = 12L * 1024 * 1024;
    private static final long MAX_VIDEO = 25L * 1024 * 1024;

    private final Path root;
    private final FileRepo files;

    public FileService(AppProperties props, FileRepo files) {
        this.root = Paths.get(props.storageDir()).toAbsolutePath().normalize();
        this.files = files;
    }

    private static String sniff(byte[] h) {
        if (h.length >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return "jpg";
        if (h.length >= 4 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "png";
        if (h.length >= 4 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F') return "pdf";
        if (h.length >= 8 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') return "mp4";
        return null;
    }

    public StoredFile store(MultipartFile f, String kind, AppUser u, Long machineId, String refType, Long refId,
                            String docType, String caption, Double lat, Double lng) throws IOException {
        if (f == null || f.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No file received");
        byte[] head;
        try (InputStream in = f.getInputStream()) {
            head = in.readNBytes(12);
        }
        String ext = sniff(head);
        String k = kind == null ? "PHOTO" : kind.toUpperCase();
        boolean ok = ext != null && switch (k) {
            case "PHOTO" -> ext.equals("jpg") || ext.equals("png");
            case "VIDEO" -> ext.equals("mp4");
            case "DOC" -> !ext.equals("mp4");
            default -> false;
        };
        if (!ok) throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Allowed: JPG or PNG photos, MP4 video, PDF documents");
        if (f.getSize() > (k.equals("VIDEO") ? MAX_VIDEO : MAX_IMAGE_OR_DOC)) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "The file is too large");
        }
        String ct = switch (ext) {
            case "jpg" -> "image/jpeg";
            case "png" -> "image/png";
            case "pdf" -> "application/pdf";
            default -> "video/mp4";
        };
        LocalDate d = LocalDate.now();
        Path dir = root.resolve(String.valueOf(d.getYear())).resolve(String.format("%02d", d.getMonthValue()));
        Files.createDirectories(dir);
        Path target = dir.resolve(UUID.randomUUID() + "." + ext).normalize();
        if (!target.startsWith(root)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid file path");
        f.transferTo(target);

        StoredFile s = new StoredFile();
        String original = f.getOriginalFilename() == null ? "file" : f.getOriginalFilename().replaceAll("[^A-Za-z0-9._ -]", "_");
        s.fileName = original.length() > 100 ? original.substring(original.length() - 100) : original;
        s.contentType = ct;
        s.sizeBytes = f.getSize();
        s.storagePath = root.relativize(target).toString();
        s.kind = k;
        s.machineId = machineId;
        s.refType = refType;
        s.refId = refId;
        s.docType = docType;
        s.caption = caption == null ? null : (caption.length() > 200 ? caption.substring(0, 200) : caption);
        s.uploadedBy = u.fullName;
        s.uploadedAt = Instant.now();
        s.lat = lat;
        s.lng = lng;
        return files.save(s);
    }

    public Resource load(StoredFile s) {
        Path p = root.resolve(s.storagePath).normalize();
        if (!p.startsWith(root) || !Files.isRegularFile(p)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "File not found");
        return new FileSystemResource(p);
    }

    /** Photos uploaded but never attached to a record are removed after a day. */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 120_000)
    public void cleanup() {
        for (StoredFile s : files.findByRefTypeIsNullAndUploadedAtBefore(Instant.now().minus(1, ChronoUnit.DAYS))) {
            if (s.machineId != null && "DOC".equals(s.kind)) continue;   // documents attached to an asset are kept
            try {
                Files.deleteIfExists(root.resolve(s.storagePath).normalize());
            } catch (IOException e) {
                log.warn("Could not delete {}", s.storagePath);
            }
            files.delete(s);
        }
    }
}
