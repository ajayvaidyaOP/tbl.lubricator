package com.tbl.lubricator.repo;

import com.tbl.lubricator.domain.NotificationRecipient;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RecipientRepo extends JpaRepository<NotificationRecipient, Long> {
    List<NotificationRecipient> findAllByOrderByChannelAscNameAsc();
    long countByChannelAndActiveTrue(String channel);
}
