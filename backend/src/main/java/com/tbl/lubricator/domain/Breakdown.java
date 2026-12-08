package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** A period in which a machine was non-functional. auto = opened by the system, otherwise raised by a person. */
@Entity
@Table(name = "breakdowns", indexes = @Index(name = "ix_bd_machine", columnList = "machineId,endAt"))
public class Breakdown {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long machineId;
    public String machineCode;
    public String category;
    @Column(length = 500) public String description;
    @Enumerated(EnumType.STRING) public Priority priority;
    public Instant startAt, endAt;
    public String status;            // OPEN, IN_PROGRESS, RESOLVED
    public boolean auto;
    public String raisedBy, resolvedBy;
    @Column(length = 500) public String resolution;
}
