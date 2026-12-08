package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.AuditEntry;
import com.tbl.lubricator.repo.AuditRepo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;

/** Who did what, from where. Kept in the database (Admin screen) and in the application log. Never records passwords or keys. */
@Service
public class AuditService {
    private static final Logger log = LoggerFactory.getLogger("audit");
    private final AuditRepo repo;

    public AuditService(AuditRepo repo) {
        this.repo = repo;
    }

    public void record(String actor, String action, String target, String ip, boolean ok, String detail) {
        AuditEntry e = new AuditEntry();
        e.ts = Instant.now();
        e.actor = clean(actor, 80);
        e.action = clean(action, 60);
        e.target = clean(target, 120);
        e.ip = clean(ip, 64);
        e.ok = ok;
        e.detail = clean(detail, 480);
        repo.save(e);
        log.info("action={} actor={} target={} ip={} ok={} detail={}", e.action, e.actor, e.target, e.ip, ok, e.detail);
    }

    /** Removes line breaks (log forging) and cuts long values. */
    private static String clean(String s, int max) {
        if (s == null) return null;
        String t = s.replaceAll("[\\r\\n\\t]", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
