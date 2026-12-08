package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "audit_log", indexes = @Index(name = "ix_audit_ts", columnList = "ts"))
public class AuditEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Instant ts;
    public String actor;
    public String action;
    public String target;
    public String ip;
    public boolean ok;
    @Column(length = 500) public String detail;
}
