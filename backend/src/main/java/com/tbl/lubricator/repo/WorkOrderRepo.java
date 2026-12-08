package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.WorkOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkOrderRepo extends JpaRepository<WorkOrder, Long> {
    List<WorkOrder> findAllByOrderByCreatedAtDesc();
    List<WorkOrder> findByMachineIdAndStatus(Long machineId, String status);
}
