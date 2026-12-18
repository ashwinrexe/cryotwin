package io.cryotwin;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class RulesTest {
    private final Sensor sensor = new Sensor(null, "Rack", SensorType.TEMP, 1, 1,
            -17, -14, "°C", SensorStatus.NORMAL, Instant.EPOCH);
    private final List<IncidentEvent> events = new ArrayList<>();
    private Rules.Streak streak;

    private List<IncidentEvent> tick(Double value) {
        sensor.id = 1L;
        var result = Rules.evaluate(sensor, new Physics.Signal(value, null), streak, events, Instant.now());
        streak = result.streak();
        result.changes().stream().filter(e -> !events.contains(e)).forEach(events::add);
        return result.changes();
    }

    @Test
    void consecutiveBreachesEscalateInPlaceWithoutDuplicates() {
        tick(-12.0);
        tick(-12.0);
        tick(-20.0);
        tick(-16.0);
        tick(-16.0);
        assertThat(events).isEmpty();
        assertThat(tick(-16.0).getFirst().severity).isEqualTo(Severity.WARNING);
        var warning = events.getFirst();
        warning.state = IncidentState.ACKNOWLEDGED;
        warning.acknowledgedAt = Instant.now();
        tick(-12.0);
        tick(-12.0);
        assertThat(sensor.status).isEqualTo(SensorStatus.WARNING);
        assertThat(tick(-12.0).getFirst().severity).isEqualTo(Severity.CRITICAL);
        assertThat(warning.escalatedAt).isNotNull();
        assertThat(warning.warningAcknowledgedAt).isNotNull();
        assertThat(warning.warningMessage).contains("warning");
        assertThat(warning.state).isEqualTo(IncidentState.OPEN);
        assertThat(warning.acknowledgedAt).isNull();
        assertThat(tick(-12.0)).isEmpty();
        assertThat(events).hasSize(1);
    }

    @Test
    void hysteresisKeepsIncidentUntilSafelyBelowWarning() {
        for (int i = 0; i < 3; i++) tick(-10.0);
        assertThat(tick(-17.1)).isEmpty();
        assertThat(events.getFirst().state).isEqualTo(IncidentState.OPEN);
        assertThat(tick(-17.4).getFirst().state).isEqualTo(IncidentState.RESOLVED);
        assertThat(sensor.status).isEqualTo(SensorStatus.NORMAL);
    }

    @Test
    void threeMissesRequiredForOffline() {
        tick(null);
        tick(null);
        assertThat(events).isEmpty();
        tick(null);
        assertThat(sensor.status).isEqualTo(SensorStatus.OFFLINE);
        tick(-20.0);
        assertThat(sensor.status).isEqualTo(SensorStatus.NORMAL);
    }

    @Test
    void outageAndThermalIncidentsKeepSeparateContexts() {
        sensor.id = 1L;
        var heat = new FaultScenario(null, FaultType.COOLING_FAILURE, Severity.CRITICAL, Instant.EPOCH, true);
        var drop = new FaultScenario(null, FaultType.PACKET_DROP, Severity.CRITICAL, Instant.EPOCH, true);
        for (var cause : List.of(heat, drop, heat)) {
            for (int i = 0; i < 5; i++) {
                var signal = new Physics.Signal(cause == heat ? -10.0 : null, cause);
                var active = events.stream().filter(e -> e.state != IncidentState.RESOLVED).toList();
                var result = Rules.evaluate(sensor, signal, streak, active, Instant.now());
                streak = result.streak();
                result.changes().stream().filter(e -> !events.contains(e)).forEach(events::add);
            }
        }
        assertThat(events).hasSize(2);
        assertThat(events.getFirst().state).isEqualTo(IncidentState.OPEN);
        assertThat(events.getLast().state).isEqualTo(IncidentState.RESOLVED);
        assertThat(sensor.status).isEqualTo(SensorStatus.CRITICAL);
    }
}
