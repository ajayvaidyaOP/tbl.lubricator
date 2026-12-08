package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.Breakdown;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BreakdownRepo extends JpaRepository<Breakdown, Long> {
    List<Breakdown> findAllByOrderByStartAtDesc();
    List<Breakdown> findByMachineIdAndEndAtIsNull(Long machineId);
}
