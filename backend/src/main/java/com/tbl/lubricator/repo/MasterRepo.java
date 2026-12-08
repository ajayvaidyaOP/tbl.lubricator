package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.MasterItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MasterRepo extends JpaRepository<MasterItem, Long> {
    List<MasterItem> findByTypeOrderByName(String type);
    List<MasterItem> findByTypeAndParentIdOrderByName(String type, Long parentId);
    boolean existsByTypeAndNameIgnoreCaseAndParentId(String type, String name, Long parentId);
}
