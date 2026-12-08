package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "notifications", indexes = @Index(name = "ix_notif_ts", columnList = "ts"))
public class Notification {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public Instant ts;
    public String machineCode;
    @Column(length = 500) public String message;
    public String channel;
    public String status;
}
