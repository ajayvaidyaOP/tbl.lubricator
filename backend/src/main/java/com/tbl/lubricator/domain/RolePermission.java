package com.tbl.lubricator.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "role_permissions", uniqueConstraints = @UniqueConstraint(columnNames = {"role_name", "module_name"}))
public class RolePermission {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Enumerated(EnumType.STRING) @Column(name = "role_name") public Role role;
    @Column(name = "module_name") public String module;
    public boolean allowed;
}
