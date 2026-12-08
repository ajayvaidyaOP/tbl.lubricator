package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** Installation and maintenance entries made by technicians (kind: INSTALL, SERVICE, REFILL). */
@Entity
@Table(name = "service_records")
public class ServiceRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Long machineId;
    public String machineCode;
    public String kind;
    @Column(length = 1000) public String notes;
    public Double greaseRefillKg;
    public String partsReplaced;
    public Double lat, lng, accuracyM;
    public Long byUserId;
    public String byName;
    public Instant createdAt;
}
