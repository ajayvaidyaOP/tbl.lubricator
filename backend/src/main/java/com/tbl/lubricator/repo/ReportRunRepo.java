package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.ReportRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReportRunRepo extends JpaRepository<ReportRun, Long> {
    List<ReportRun> findTop20ByOrderByGeneratedAtDesc();
}
