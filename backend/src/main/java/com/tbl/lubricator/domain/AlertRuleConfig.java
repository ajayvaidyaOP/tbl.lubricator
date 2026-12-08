package com.tbl.lubricator.domain;

import jakarta.persistence.*;

/** One row per rule (pump, plc, battery, solar, grease, door, temperature, sensor, service, cof). */
@Entity
@Table(name = "alert_rules")
public class AlertRuleConfig {
    @Id public String paramKey;
    public boolean enabled = true;
    @Enumerated(EnumType.STRING) public Priority priority = Priority.MEDIUM;
    /** comma separated: app, email, whatsapp, sms */
    public String channels = "app";
}
