package com.tbl.lubricator.domain;

/**
 * RDSO colour coding: GREEN operational, YELLOW attention required, RED non-functional.
 * UNDER_SERVICE = a work order is in progress on the machine. PENDING = registered but no data yet.
 */
public enum Status { PENDING, GREEN, YELLOW, RED, UNDER_SERVICE }
