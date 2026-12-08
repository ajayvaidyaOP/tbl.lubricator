package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.Reading;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface ReadingRepo extends JpaRepository<Reading, Long> {
    List<Reading> findByMachineCodeAndTsAfterOrderByTsAsc(String machineCode, Instant after);
}
