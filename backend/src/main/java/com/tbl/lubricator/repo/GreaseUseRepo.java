package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.GreaseUse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;

public interface GreaseUseRepo extends JpaRepository<GreaseUse, Long> {
    @Query("select coalesce(sum(g.kg), 0.0) from GreaseUse g where g.ts >= :since and g.machineCode in :codes")
    double sumSince(@Param("since") Instant since, @Param("codes") Collection<String> codes);
}
