package com.tbl.lubricator.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "settings")
public class Setting {
    @Id @Column(name = "setting_key") public String settingKey;
    @Column(name = "setting_value", length = 200) public String settingValue;
}
