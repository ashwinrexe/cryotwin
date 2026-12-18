package io.cryotwin;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "fault_scenarios")
public class FaultScenario extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id")
    Zone zone;
    @Enumerated(EnumType.STRING)
    FaultType faultType;
    @Enumerated(EnumType.STRING)
    Severity severity;
    Instant startedAt;
    Instant endedAt;
    Instant expiresAt;
    boolean active;

    protected FaultScenario() {}

    FaultScenario(Zone zone, FaultType faultType, Severity severity, Instant startedAt,
            boolean active) {
        this.zone = zone;
        this.faultType = faultType;
        this.severity = severity;
        this.startedAt = startedAt;
        this.active = active;
    }
}
