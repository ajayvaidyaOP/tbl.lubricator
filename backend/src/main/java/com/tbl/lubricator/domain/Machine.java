package com.tbl.lubricator.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/** One track-based lubricator: RDSO 2.0 A asset register fields, location, hardware details and the latest reported values. */
@Entity
@Table(name = "machines")
public class Machine {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(unique = true, nullable = false) public String machineCode;   // "TBL ID" / Lubricator ID
    public String serialNo, model;

    // asset register
    public String name, zone, division, section, lineType, stationFrom, stationTo, kmChainage;
    public String sseJurisdiction, adenJurisdiction, curveNo, contractCategory;
    public Double curveDegree, curveLengthM;

    // location captured by the technician's phone at installation
    public Double lat, lng, accuracyM;

    // commissioning, warranty and hardware
    public String commissioningStatus;
    public LocalDate manufacturingDate, warrantyStart, warrantyEnd;
    public String plcSerial, pumpMotorSerial, solarPanelDetails, batteryDetails, simImei, firmwareVersion, lubricantType, lubricantBatch;

    public Instant createdAt, installedAt, lastServiceAt, lastSeen;
    public Long assignedTechnicianId;

    /** true while a work order is in progress on the machine */
    public boolean underService = false;
    /** demo machines driven by the simulator */
    public boolean simulated = false;

    /** SHA-256 of this machine's own secret key. The key itself is shown once and never stored. */
    @JsonIgnore public String deviceKeyHash;

    // latest reported values
    public Double batteryV, batteryPct, greasePct, solarA, tempC;
    public Boolean charging, door1, door2, door3, pumpOn;
    public Long wheelCount, pumpRuns;
    /** trains reported by SMS ("TRAIN PASSED"); the Genie Pro does not send wheel counts by SMS */
    public Long trainCount;
    public Instant lastTrainAt;
    /** last seen state of the Genie Pro train register, so one train is counted once, not on every poll */
    public Boolean trainSignal;
    public Integer signalDbm;
    public Instant doorOpenSince;
    /** wheel counter at the start of the day, so "wheels today" can be shown */
    public Long wheelBase;
    public LocalDate wheelBaseDate;

    // last CoF inspection
    public Instant lastCofAt;
    public String lastCofResult;
    public Double lastCofValue;

    @Enumerated(EnumType.STRING) public Status status = Status.PENDING;
    @Column(length = 500) public String statusReason;

    @JsonProperty("hasDeviceKey")
    public boolean hasDeviceKey() {
        return deviceKeyHash != null;
    }
}
