package com.tbl.lubricator.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.time.Instant;

/** Photo, video or document. kind: PHOTO, VIDEO, DOC. refType/refId link it to a record (COF, BREAKDOWN). */
@Entity
@Table(name = "stored_files", indexes = @Index(name = "ix_file_ref", columnList = "refType,refId"))
public class StoredFile {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public String fileName;
    public String contentType;
    public long sizeBytes;
    @JsonIgnore public String storagePath;
    public String kind;
    public Long machineId;
    public String refType;
    public Long refId;
    public String docType;
    public String caption;
    public String uploadedBy;
    public Instant uploadedAt;
    public Double lat, lng;
}
