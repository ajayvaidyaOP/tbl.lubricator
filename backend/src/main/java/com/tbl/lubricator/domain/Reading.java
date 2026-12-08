package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "readings", indexes = @Index(name = "ix_reading_machine_ts", columnList = "machineCode,ts"))
public class Reading {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public String machineCode;
    public Instant ts;
    public Double batteryV, batteryPct, greasePct, solarA, tempC;
    public Boolean charging, door1, door2, door3, pumpOn;
    public Long wheelCount, pumpRuns;
    public Integer signalDbm;
}
