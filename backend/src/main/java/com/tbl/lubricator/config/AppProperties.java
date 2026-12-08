package com.tbl.lubricator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "tbl")
public record AppProperties(Security security, Bootstrap bootstrap, Limits limits, Simulator simulator, String storageDir) {
    public record Security(String cookieName, boolean cookieSecure, int idleMinutes, int absoluteMinutes,
                           int maxFailedLogins, int lockMinutes, int loginPerMinute, int ingestPerMinute) {}
    public record Bootstrap(String adminUsername, String adminPassword) {}
    public record Limits(int commLossMinutes, double batteryLowV, double batteryCriticalV, double chargingDetectV,
                         double greaseLowPct, double greaseEmptyPct, int serviceIntervalDays, int wheelsPerDose) {}
    public record Simulator(boolean enabled, long intervalMs) {}
}
