package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepo extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByUsername(String username);
    boolean existsByUsername(String username);
    List<AppUser> findByRole(Role role);
    long countByRoleAndActiveTrue(Role role);
}
