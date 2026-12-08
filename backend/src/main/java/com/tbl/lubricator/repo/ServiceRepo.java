package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.ServiceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ServiceRepo extends JpaRepository<ServiceRecord, Long> {
    List<ServiceRecord> findByMachineIdOrderByCreatedAtDesc(Long machineId);
}
