package io.cryotwin;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class PhysicsTest {
    private Zone zone(long id, int x, int y) {
        var z = new Zone(null, "Freezer", ZoneType.FREEZER, x, y, 12, 8, -20);
        z.id = id;
        return z;
    }

    private Sensor sensor(Zone zone, SensorType type) {
        return new Sensor(zone, "Probe", type, 0, 0, 3000, 3500, "", SensorStatus.NORMAL, Instant.EPOCH);
    }

    @Test
    void coolingFailureWarmsSharedWallsAndStopsCompressor() {
        var z = zone(1, 0, 0);
        var faults = List.of(new FaultScenario(z, FaultType.COOLING_FAILURE, Severity.CRITICAL, Instant.EPOCH, true));
        var initial = new Physics.Climate(0, 0);
        var warmer = initial;
        for (int i = 0; i < 10; i++) warmer = Physics.advance(z, warmer, faults, 1);
        assertThat(warmer.heat()).isGreaterThan(4);
        assertThat(Physics.sample(sensor(z, SensorType.TEMP), warmer, faults).value()).isGreaterThan(-16.0);
        assertThat(Physics.sample(sensor(z, SensorType.COMPRESSOR), warmer, faults).value()).isZero();
        assertThat(Physics.advance(zone(2, 12, 0), initial, faults, 10).heat()).isBetween(0.4, 0.6);
        assertThat(Physics.advance(zone(3, 12, 8), initial, faults, 10).heat()).isZero();
        assertThat(Physics.advance(z, warmer, List.of(), 5).heat()).isLessThan(warmer.heat());
    }

    @Test
    void doorIncreasesMoistureHeatAndCompressorLoad() {
        var z = zone(1, 0, 0);
        var faults = List.of(new FaultScenario(z, FaultType.DOOR_STUCK_OPEN, Severity.CRITICAL, Instant.EPOCH, true));
        var c = Physics.advance(z, new Physics.Climate(0, 0), faults, 5);
        assertThat(c.heat()).isPositive();
        assertThat(c.moisture()).isPositive();
        assertThat(Physics.sample(sensor(z, SensorType.DOOR), c, faults).value()).isOne();
        assertThat(Physics.sample(sensor(z, SensorType.COMPRESSOR), c, faults).value()).isGreaterThan(3000);
    }
}
