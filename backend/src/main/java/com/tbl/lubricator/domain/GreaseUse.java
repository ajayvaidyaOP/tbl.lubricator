package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** Grease consumed, worked out from drops in the tank level. */
@Entity
@Table(name = "grease_use", indexes = @Index(name = "ix_grease_ts", columnList = "ts"))
public class GreaseUse {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public String machineCode;
    public Instant ts;
    public double kg;
}
