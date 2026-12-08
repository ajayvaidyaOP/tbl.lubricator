package com.tbl.lubricator.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "notification_recipients")
public class NotificationRecipient {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public String channel;
    public String name;
    public String contact;
    public boolean active = true;
}
