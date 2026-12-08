package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "work_orders", indexes = @Index(name = "ix_wo_machine", columnList = "machineId,status"))
public class WorkOrder {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(unique = true) public String woNo;
    public Long machineId;
    public String machineCode;
    public String type;
    @Column(length = 500) public String issue;
    @Enumerated(EnumType.STRING) public Priority priority = Priority.MEDIUM;
    public String status = "OPEN";          // OPEN, IN_PROGRESS, COMPLETED, CANCELLED
    public LocalDate dueDate;
    public Instant createdAt, startedAt, completedAt;
    public String createdBy;
    public Long assignedToId;
    public String assignedToName;
    @Column(length = 1000) public String notes;
    @Column(length = 300) public String partsUsed;
}
