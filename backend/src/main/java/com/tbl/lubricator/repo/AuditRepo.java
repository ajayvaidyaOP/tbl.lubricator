package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.AuditEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface AuditRepo extends JpaRepository<AuditEntry, Long> {
    List<AuditEntry> findTop200ByOrderByTsDesc();
    List<AuditEntry> findByActionAndTsAfter(String action, Instant after);
}
