package com.tbl.lubricator.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "spare_parts")
public class SparePart {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(unique = true, nullable = false) public String partNo;
    public String name;
    public String unit = "pcs";
    public int qty;
    public int minQty;
    public String location;
}
