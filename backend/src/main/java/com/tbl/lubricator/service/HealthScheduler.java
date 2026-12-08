package com.tbl.lubricator.service;

import com.tbl.lubricator.domain.Machine;
import com.tbl.lubricator.repo.MachineRepo;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every minute: catches machines that stopped reporting (communication loss) and overdue services. */
@Component
public class HealthScheduler {
    private final MachineRepo machines;
    private final HealthService health;

    public HealthScheduler(MachineRepo machines, HealthService health) {
        this.machines = machines;
        this.health = health;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 20_000)
    public void scan() {
        for (Machine m : machines.findAll()) health.refresh(m.id);
    }
}
