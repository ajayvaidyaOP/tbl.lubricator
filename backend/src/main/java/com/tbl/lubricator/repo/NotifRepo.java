package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotifRepo extends JpaRepository<Notification, Long> {
    List<Notification> findTop20ByOrderByTsDesc();
}
