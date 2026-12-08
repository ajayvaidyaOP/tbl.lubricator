package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.SparePart;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SparePartRepo extends JpaRepository<SparePart, Long> {
    List<SparePart> findAllByOrderByNameAsc();
}
