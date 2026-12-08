package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "alert_events", indexes = @Index(name = "ix_alert_machine", columnList = "machineId,resolvedAt"))
public class AlertEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long machineId;
    public String machineCode;
    @Enumerated(EnumType.STRING) public AlertType type;
    @Enumerated(EnumType.STRING) public Status severity;
    @Enumerated(EnumType.STRING) public Priority priority;
    public String category;
    @Column(length = 500) public String message;
    public Instant createdAt, resolvedAt, acknowledgedAt;
    public String acknowledgedBy;
}
