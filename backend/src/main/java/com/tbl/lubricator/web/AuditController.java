package com.tbl.lubricator.web;

import com.tbl.lubricator.domain.AuditEntry;
import com.tbl.lubricator.repo.AuditRepo;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/audit")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {
    private final AuditRepo repo;

    public AuditController(AuditRepo repo) {
        this.repo = repo;
    }

    @GetMapping
    public List<AuditEntry> latest() {
        return repo.findTop200ByOrderByTsDesc();
    }
}
