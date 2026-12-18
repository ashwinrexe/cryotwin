package io.cryotwin;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "cryotwin.paused=true")
@ActiveProfiles("dev")
@Transactional
class SandboxSeederTest {
    @Test
    void seedsOnceWithAllSensorTypesInsideZones(@Autowired SandboxSeeder seeder,
            @Autowired FloorplanRepository plans, @Autowired ZoneRepository zones,
            @Autowired SensorRepository sensors) {
        var original = sensors.findAll();
        assertThat(original).hasSize(16);
        assertThat(original).extracting(s -> s.sensorType).contains(SensorType.values());
        original.forEach(sensor -> {
            assertThat(sensor.gridX).isBetween(0, sensor.zone.gridW - 1);
            assertThat(sensor.gridY).isBetween(0, sensor.zone.gridH - 1);
            assertThat(sensor.status).isEqualTo(SensorStatus.NORMAL);
        });
        seeder.run(null);
        assertThat(plans.count()).isOne();
        assertThat(zones.count()).isEqualTo(4);
        assertThat(sensors.findAll()).containsExactlyInAnyOrderElementsOf(original);
    }
}
