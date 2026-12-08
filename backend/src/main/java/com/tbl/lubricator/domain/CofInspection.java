package com.tbl.lubricator.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** One Coefficient-of-Friction inspection (IRS:T-48 Rev. 7): 3 points x left/right rail, before / mid / after lubrication. */
@Entity
@Table(name = "cof_inspections", indexes = @Index(name = "ix_cof_machine", columnList = "machineId,inspectionAt"))
public class CofInspection {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(unique = true) public String reportNo;
    public Long machineId;
    public String machineCode;
    public String inspectionType;          // ROUTINE, POST_MAINTENANCE, COMPLAINT
    public Instant inspectionAt;
    public String inspectorName, inspectorEmpId;
    public Long inspectorUserId;
    public Double lat, lng, accuracyM;

    public String zone, division, section, lineType, stationFrom, stationTo, kmChainage, sseJurisdiction, adenJurisdiction, curveNo;
    public Double curveDegree, curveLengthM;

    public Double p1Left, p1Right, p2Left, p2Right, p3Left, p3Right;
    public Double cofBefore, cofMid, cofAfter;
    public String result;                  // COMPLIANT, MARGINAL, NON_COMPLIANT
    public Double ambientTempC;
    public String weather;
    @Column(length = 500) public String remarks;

    public Instant createdAt;
    public String status;                  // LOGGED, REVIEWED, APPROVED
    public String reviewedBy, reviewerDesignation, approvedBy, approverDesignation;
    public Instant reviewedAt, approvedAt;
}
