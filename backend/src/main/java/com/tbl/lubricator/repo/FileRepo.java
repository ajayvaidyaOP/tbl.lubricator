package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface FileRepo extends JpaRepository<StoredFile, Long> {
    List<StoredFile> findByRefTypeAndRefId(String refType, Long refId);
    List<StoredFile> findByMachineIdAndKindOrderByUploadedAtDesc(Long machineId, String kind);
    List<StoredFile> findByRefTypeIsNullAndUploadedAtBefore(Instant before);
}
