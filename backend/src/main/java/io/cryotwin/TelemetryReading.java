package io.cryotwin;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "telemetry_readings")
public class TelemetryReading extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sensor_id")
    Sensor sensor;
    Double value;
    boolean isDropped;
    @Enumerated(EnumType.STRING)
    FaultType faultContext;
    Instant recordedAt;
    @Enumerated(EnumType.STRING)
    SensorStatus status;

    protected TelemetryReading() {}

    TelemetryReading(Sensor sensor, Double value, FaultType faultContext, Instant recordedAt) {
        this.sensor = sensor;
        this.status = sensor.status;
        this.value = value;
        this.isDropped = value == null;
        this.faultContext = faultContext;
        this.recordedAt = recordedAt;
    }
}
