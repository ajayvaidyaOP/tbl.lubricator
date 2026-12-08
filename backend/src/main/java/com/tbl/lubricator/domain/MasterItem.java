package com.tbl.lubricator.domain;

import jakarta.persistence.*;

/** Master data lists: ZONE, DIVISION (parent = zone), SECTION (parent = division), STATION. */
@Entity
@Table(name = "master_items")
public class MasterItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "item_type") public String type;
    @Column(name = "item_name") public String name;
    public Long parentId;
}
