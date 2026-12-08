package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.AlertRuleConfig;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RuleRepo extends JpaRepository<AlertRuleConfig, String> {}
