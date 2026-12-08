package com.tbl.lubricator.service;

import org.springframework.stereotype.Component;

/**
 * Estimated charge for a 12.8 V LiFePO4 pack.
 * LiFePO4 voltage is almost flat across most of its range and rises while the solar charger is working,
 * so the percentage is only recalculated from a RESTING voltage (not charging, pump idle) and is smoothed.
 * The curve values are EXAMPLES: replace them with the AMPMAX datasheet values and check them in the pilot.
 */
@Component
public class BatteryEstimator {
    private static final double[][] CURVE = {
            {10.0, 0}, {12.5, 5}, {12.8, 9}, {12.9, 14}, {13.0, 20},
            {13.1, 30}, {13.2, 40}, {13.25, 50}, {13.3, 70}, {13.4, 90}, {13.6, 100}
    };

    public double fromRestingVoltage(double v) {
        if (v <= CURVE[0][0]) return 0;
        if (v >= CURVE[CURVE.length - 1][0]) return 100;
        for (int i = 1; i < CURVE.length; i++) {
            if (v <= CURVE[i][0]) {
                double v0 = CURVE[i - 1][0], p0 = CURVE[i - 1][1];
                double v1 = CURVE[i][0], p1 = CURVE[i][1];
                return p0 + (v - v0) * (p1 - p0) / (v1 - v0);
            }
        }
        return 100;
    }

    /** previous = last stored estimate (may be null). Returns the new estimate rounded to one decimal. */
    public double estimate(Double previous, double volts, boolean charging, boolean pumpOn) {
        boolean rested = !charging && !pumpOn;
        double result;
        if (rested) {
            double raw = fromRestingVoltage(volts);
            result = previous == null ? raw : previous * 0.7 + raw * 0.3;
        } else {
            result = previous != null ? previous : fromRestingVoltage(volts);
        }
        return Math.round(result * 10.0) / 10.0;
    }
}
