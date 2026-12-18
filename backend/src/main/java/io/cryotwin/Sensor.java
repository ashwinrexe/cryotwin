package io.cryotwin;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "sensors")
public class Sensor extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id")
    Zone zone;
    String label;
    @Enumerated(EnumType.STRING)
    SensorType sensorType;
    @Column(name = "grid_x")
    Integer gridX;
    @Column(name = "grid_y")
    int gridY;
    double warningThreshold;
    double criticalThreshold;
    String unit;
    @Enumerated(EnumType.STRING)
    SensorStatus status;
    Instant createdAt;

    protected Sensor() {}

    Sensor(Zone zone, String label, SensorType sensorType, int gridX,
            int gridY, double warningThreshold, double criticalThreshold,
            String unit, SensorStatus status, Instant createdAt) {
        this.zone = zone;
        this.label = label;
        this.sensorType = sensorType;
        this.gridX = gridX;
        this.gridY = gridY;
        this.warningThreshold = warningThreshold;
        this.criticalThreshold = criticalThreshold;
        this.unit = unit;
        this.status = status;
        this.createdAt = createdAt;
    }
}
