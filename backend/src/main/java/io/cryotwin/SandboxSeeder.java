package io.cryotwin;

import java.time.Instant;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import static io.cryotwin.SensorType.*;

@Component
class SandboxSeeder implements ApplicationRunner {
    private final FloorplanRepository plans;
    private final ZoneRepository zones;
    private final SensorRepository sensors;

    SandboxSeeder(FloorplanRepository plans, ZoneRepository zones, SensorRepository sensors) {
        this.plans = plans;
        this.zones = zones;
        this.sensors = sensors;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (plans.count() != 0) {
            return;
        }
        var plan = plans.save(new Floorplan("Cold-Storage Sandbox", 24, 16, true, Instant.now()));
        var freezer = zones.save(new Zone(plan, "Freezer A", ZoneType.FREEZER, 0, 0, 12, 8, -20));
        var chiller = zones.save(new Zone(plan, "Chiller B", ZoneType.CHILLER, 12, 0, 12, 8, 3));
        var dock = zones.save(new Zone(plan, "Loading Dock", ZoneType.LOADING_DOCK, 0, 8, 12, 8, 12));
        var power = zones.save(new Zone(plan, "Power Room", ZoneType.POWER_ROOM, 12, 8, 12, 8, 22));

        add(freezer, TEMP, "Rack A", 2, 1, -17, -14, "°C");
        add(freezer, HUMIDITY, "Return air", 8, 1, 85, 95, "%");
        add(freezer, COMPRESSOR, "Compressor A", 2, 5, 3100, 3500, "RPM");
        add(freezer, DOOR, "Freezer door", 8, 6, 0.5, 1, "binary");
        add(freezer, POWER, "Freezer load", 5, 3, 6500, 8000, "W");

        add(chiller, TEMP, "Rack B", 2, 1, 5, 8, "°C");
        add(chiller, HUMIDITY, "Chiller air", 8, 1, 88, 95, "%");
        add(chiller, COMPRESSOR, "Compressor B", 2, 5, 2900, 3400, "RPM");
        add(chiller, DOOR, "Chiller door", 8, 6, 0.5, 1, "binary");
        add(chiller, POWER, "Chiller load", 5, 3, 4200, 5500, "W");

        add(dock, TEMP, "Staging area", 2, 2, 16, 20, "°C");
        add(dock, HUMIDITY, "Dock air", 8, 2, 80, 92, "%");
        add(dock, DOOR, "Bay shutter", 5, 6, 0.5, 1, "binary");

        add(power, TEMP, "Panel air", 2, 2, 30, 38, "°C");
        add(power, POWER, "Main feeder", 8, 2, 12000, 15000, "W");
        add(power, HUMIDITY, "Switchgear air", 5, 6, 65, 80, "%");
    }

    // Coordinates are zero-based and relative to the zone origin.
    private void add(Zone zone, SensorType type, String label, int x, int y,
                     double warning, double critical, String unit) {
        sensors.save(new Sensor(zone, label, type, x, y, warning, critical,
                unit, SensorStatus.NORMAL, Instant.now()));
    }
}
