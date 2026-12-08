package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.CofInspection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CofRepo extends JpaRepository<CofInspection, Long> {
    List<CofInspection> findAllByOrderByInspectionAtDesc();
    long countByReportNoStartingWith(String prefix);
}
