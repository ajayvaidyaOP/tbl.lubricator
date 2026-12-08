package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.Role;
import com.tbl.lubricator.domain.RolePermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PermRepo extends JpaRepository<RolePermission, Long> {
    Optional<RolePermission> findByRoleAndModule(Role role, String module);
}
