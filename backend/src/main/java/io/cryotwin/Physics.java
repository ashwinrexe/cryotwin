package io.cryotwin;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import static io.cryotwin.FaultType.*;

final class Physics {
    record Climate(double heat, double moisture) {}
    record Signal(Double value, FaultScenario cause) {}

    private static boolean adjacent(Zone a, Zone b) {
        int dx = Math.min(a.gridX + a.gridW, b.gridX + b.gridW) - Math.max(a.gridX, b.gridX);
        int dy = Math.min(a.gridY + a.gridH, b.gridY + b.gridH) - Math.max(a.gridY, b.gridY);
        return dx == 0 && dy > 0 || dy == 0 && dx > 0;
    }

    static FaultScenario cause(Zone zone, SensorType type, List<FaultScenario> faults) {
        FaultScenario neighbor = null;
        FaultScenario local = null;
        for (var f : faults) {
            if (!f.zone.getId().equals(zone.getId())) {
                if (type == SensorType.TEMP && f.faultType == COOLING_FAILURE && adjacent(zone, f.zone))
                    neighbor = f;
                continue;
            }
            if (f.faultType == PACKET_DROP) return f;
            boolean affects = switch (type) {
                case DOOR, HUMIDITY -> f.faultType == DOOR_STUCK_OPEN;
                case POWER -> f.faultType == POWER_SPIKE;
                case COMPRESSOR, TEMP -> f.faultType == COOLING_FAILURE || f.faultType == DOOR_STUCK_OPEN;
            };
            if (affects && (local == null || f.faultType == COOLING_FAILURE)) local = f;
        }
        return local == null ? neighbor : local;
    }

    static Climate advance(Zone z, Climate before, List<FaultScenario> faults, int seconds) {
        double gain = 0;
        boolean open = false;
        for (var f : faults) {
            boolean local = f.zone.getId().equals(z.getId());
            double factor = f.severity == Severity.CRITICAL ? 1 : 0.6;
            if (f.faultType == COOLING_FAILURE)
                gain += factor * (local ? 0.45 : adjacent(z, f.zone) ? 0.055 : 0);
            if (local && f.faultType == DOOR_STUCK_OPEN) {
                open = true;
                gain += 0.24 * factor;
            }
        }
        double heat = before.heat();
        double moisture = before.moisture();
        for (int i = 0; i < seconds; i++) {
            heat = gain == 0 ? Math.max(0, heat * 0.9 - 0.12)
                    : Math.min(32 - z.targetTempC, heat * 0.99 + gain);
            moisture = open ? Math.min(45, moisture + 1.6) : Math.max(0, moisture - 2);
        }
        return new Climate(heat, moisture);
    }

    static Signal sample(Sensor s, Climate c, List<FaultScenario> faults) {
        var f = cause(s.zone, s.sensorType, faults);
        var type = f == null ? null : f.faultType;
        if (type == PACKET_DROP) return new Signal(null, f);
        double noise = ThreadLocalRandom.current().nextDouble(-1, 1);
        double value = switch (s.sensorType) {
            case TEMP -> s.zone.targetTempC + c.heat + noise * 0.15;
            case DOOR -> type == DOOR_STUCK_OPEN ? 1 : 0;
            case HUMIDITY -> Math.min(100, (switch (s.zone.zoneType) {
                case FREEZER -> 74;
                case CHILLER -> 79;
                case LOADING_DOCK -> 61;
                case POWER_ROOM -> 44;
            }) + c.moisture + noise);
            case COMPRESSOR -> type == COOLING_FAILURE ? 0 :
                    2100 + noise * 65 + (type == DOOR_STUCK_OPEN ? 1050 : 0) + Math.min(650, c.heat * 85);
            case POWER -> type == POWER_SPIKE ? Math.max(1, s.criticalThreshold) * (1.25 + noise * 0.08)
                    : (switch (s.zone.zoneType) {
                        case FREEZER -> 4800;
                        case CHILLER -> 3200;
                        case LOADING_DOCK -> 1200;
                        case POWER_ROOM -> 9600;
                    }) * (1 + noise * 0.025);
        };
        return new Signal(Math.round(value * 100) / 100.0, f);
    }
}
