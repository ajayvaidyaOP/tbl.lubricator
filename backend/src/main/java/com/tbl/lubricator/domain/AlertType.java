package com.tbl.lubricator.domain;

/** Every condition the system can raise. param = the alert rule it belongs to (Settings > Alert rules). */
public enum AlertType {
    COMM_LOSS(Status.RED, "Communication loss", "plc", Priority.HIGH, "PLC / Communication"),
    COMM_DELAY(Status.YELLOW, "Communication delay", "plc", Priority.HIGH, "PLC / Communication"),
    POWER_CRITICAL(Status.RED, "Battery critical", "battery", Priority.MEDIUM, "Power (Battery / Solar)"),
    POWER_LOW(Status.YELLOW, "Battery low", "battery", Priority.MEDIUM, "Power (Battery / Solar)"),
    SOLAR_CRITICAL(Status.YELLOW, "Solar charging very low", "solar", Priority.MEDIUM, "Power (Battery / Solar)"),
    SOLAR_LOW(Status.YELLOW, "Solar charging low", "solar", Priority.MEDIUM, "Power (Battery / Solar)"),
    TEMP_CRITICAL(Status.RED, "Enclosure temperature critical", "temperature", Priority.MEDIUM, "Door / Safety / Others"),
    TEMP_HIGH(Status.YELLOW, "Enclosure temperature high", "temperature", Priority.MEDIUM, "Door / Safety / Others"),
    GREASE_EMPTY(Status.RED, "Grease empty", "grease", Priority.MEDIUM, "Level / Refill (Grease)"),
    GREASE_LOW(Status.YELLOW, "Grease low", "grease", Priority.MEDIUM, "Level / Refill (Grease)"),
    DOOR_OPEN(Status.YELLOW, "Door open", "door", Priority.LOW, "Door / Safety / Others"),
    LUBRICATOR_FAILURE(Status.RED, "Lubricator failure", "pump", Priority.HIGH, "Pump / Grease System"),
    PUMP_WARN(Status.YELLOW, "Pump missed a cycle", "pump", Priority.HIGH, "Pump / Grease System"),
    SENSOR_FAULT(Status.RED, "Sensor malfunction", "sensor", Priority.MEDIUM, "Door / Safety / Others"),
    SERVICE_DUE(Status.YELLOW, "Service due", "service", Priority.LOW, "Door / Safety / Others"),
    COF_NON_COMPLIANT(Status.YELLOW, "CoF non-compliant", "cof", Priority.HIGH, "Door / Safety / Others"),
    COF_MARGINAL(Status.YELLOW, "CoF marginal", "cof", Priority.HIGH, "Door / Safety / Others");

    public final Status severity;
    public final String label;
    public final String param;
    public final Priority priority;
    public final String category;

    AlertType(Status severity, String label, String param, Priority priority, String category) {
        this.severity = severity;
        this.label = label;
        this.param = param;
        this.priority = priority;
        this.category = category;
    }
}
