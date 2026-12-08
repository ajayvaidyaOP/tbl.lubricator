package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.AlertEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface AlertRepo extends JpaRepository<AlertEvent, Long> {
    List<AlertEvent> findByMachineIdAndResolvedAtIsNull(Long machineId);
    List<AlertEvent> findByResolvedAtIsNullOrderByCreatedAtDesc();
    List<AlertEvent> findTop100ByOrderByCreatedAtDesc();
    List<AlertEvent> findByCreatedAtAfter(Instant after);
}
