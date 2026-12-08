package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.Setting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettingRepo extends JpaRepository<Setting, String> {}
