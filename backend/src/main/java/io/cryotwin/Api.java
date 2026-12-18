package io.cryotwin;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

final class Api {
    record Control(Boolean paused, Integer speed) {}
    record Injection(@NotNull @Positive Long zoneId, @NotNull FaultType faultType,
                     Severity severity, @Positive @Max(3600) Integer durationSeconds) {}
    record Placement(@NotNull @Positive Long zoneId, @NotBlank @Size(max=80) String label,
                     @NotNull SensorType sensorType, @NotNull @PositiveOrZero Integer gridX,
                     @NotNull @PositiveOrZero Integer gridY, @NotNull Double warningThreshold,
                     @NotNull Double criticalThreshold) {}
    record Edit(@Size(max=80) String label, @PositiveOrZero Integer gridX,
                @PositiveOrZero Integer gridY, Double warningThreshold, Double criticalThreshold) {}

    record Plan(Long id, String name, int widthCols, int heightRows, boolean isSandbox) {
        Plan(Floorplan p) { this(p.id, p.name, p.widthCols, p.heightRows, p.isSandbox); }
    }
    record Area(Long id, String name, ZoneType zoneType, int gridX, int gridY,
                int gridW, int gridH, double targetTempC) {
        Area(Zone z) { this(z.id, z.name, z.zoneType, z.gridX, z.gridY, z.gridW, z.gridH, z.targetTempC); }
    }
    record Device(Long id, Long zoneId, String label, SensorType sensorType, int gridX, int gridY,
                  double warningThreshold, double criticalThreshold, String unit, SensorStatus status) {
        Device(Sensor s) {
            this(s.id, s.zone.getId(), s.label, s.sensorType, s.gridX, s.gridY,
                    s.warningThreshold, s.criticalThreshold, s.unit, s.status);
        }
    }
    record Fault(Long id, Long zoneId, FaultType faultType, Severity severity, Instant startedAt,
                 Instant expiresAt, Instant endedAt, boolean active) {
        Fault(FaultScenario f) {
            this(f.id, f.zone.getId(), f.faultType, f.severity, f.startedAt, f.expiresAt, f.endedAt, f.active);
        }
    }
    record Incident(Long id, Long zoneId, Long sensorId, Long faultScenarioId, Severity severity,
                    IncidentState state, String message, Double triggeredValue, Instant createdAt,
                    Instant acknowledgedAt, Instant resolvedAt, Instant escalatedAt,
                    String warningMessage, Instant warningAcknowledgedAt) {
        Incident(IncidentEvent e) {
            this(e.id, e.zone.getId(), e.sensor.getId(), e.faultScenario == null ? null : e.faultScenario.getId(),
                    e.severity, e.state, e.message, e.triggeredValue, e.createdAt, e.acknowledgedAt, e.resolvedAt,
                    e.escalatedAt, e.warningMessage, e.warningAcknowledgedAt);
        }
    }
    record Sample(Long sensorId, Double value, SensorStatus status, boolean dropped, FaultType faultContext) {
        Sample(TelemetryReading r) { this(r.sensor.getId(), r.value, r.status, r.isDropped, r.faultContext); }
    }
    record Frame(Instant recordedAt, List<Sample> readings) {}
    record Configuration(Instant recordedAt, Device sensor, boolean estimated) {}
    record Replay(List<Frame> frames, List<Incident> incidents, List<Configuration> configurations) {}
    record Tick(Instant recordedAt, Control control, List<Sample> readings, List<Incident> incidents,
                List<Fault> activeFaults) {}
    record Sandbox(Plan floorplan, List<Area> zones, List<Device> sensors, List<Fault> activeFaults,
                   List<Incident> incidents, Control control, List<Sample> readings) {}
}
