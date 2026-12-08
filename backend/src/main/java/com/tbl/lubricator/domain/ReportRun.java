package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "report_runs")
public class ReportRun {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public String name;
    @Column(name = "report_type") public String type;
    public LocalDate fromDate, toDate;
    public String zone, division, section;
    public String generatedBy;
    public Instant generatedAt;
}
