package io.cryotwin;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "incident_events")
public class IncidentEvent extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id")
    Zone zone;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sensor_id")
    Sensor sensor;
    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "fault_scenario_id")
    FaultScenario faultScenario;
    @Enumerated(EnumType.STRING)
    Severity severity;
    @Enumerated(EnumType.STRING)
    IncidentState state;
    String message;
    Double triggeredValue;
    Instant createdAt;
    Instant acknowledgedAt;
    Instant resolvedAt;
    Instant escalatedAt;
    String warningMessage;
    Instant warningAcknowledgedAt;

    protected IncidentEvent() {}

    IncidentEvent(Zone zone, Sensor sensor, Severity severity, IncidentState state,
            String message, Instant createdAt) {
        this.zone = zone;
        this.sensor = sensor;
        this.severity = severity;
        this.state = state;
        this.message = message;
        this.createdAt = createdAt;
    }
}
