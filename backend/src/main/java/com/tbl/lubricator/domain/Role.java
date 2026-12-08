package com.tbl.lubricator.domain;

/**
 * Login types. The ORDER is fixed: it matches the letters A O M S T R V in the Access Rights Matrix defaults.
 * canWrite = may change records (when the screen is also open to the role).
 */
public enum Role {
    ADMIN(true), OPERATIONS(true), MAINTENANCE(true), SUPERVISOR(true), TECHNICIAN(true), RAILWAY(false), VIEWER(false);

    public final boolean canWrite;

    Role(boolean canWrite) {
        this.canWrite = canWrite;
    }
}
