package io.cryotwin;

import jakarta.validation.Valid;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static io.cryotwin.Api.*;

@RestController
@RequestMapping("/api")
@Transactional(readOnly = true)
class SandboxController {
    private final Store store;
    private final Simulation simulation;

    SandboxController(Store store, Simulation simulation) {
        this.store = store;
        this.simulation = simulation;
    }

    @GetMapping("/health")
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    Map<String, String> health() { return Map.of("status", "UP"); }

    @GetMapping("/sandbox")
    Sandbox sandbox() {
        var plan = new Plan(store.plan(false));
        var zones = store.zones().stream().map(Area::new).toList();
        var devices = sensors();
        var ids = devices.stream().map(Device::id).toList();
        var recent = store.em.createQuery("from IncidentEvent order by createdAt desc, id desc", IncidentEvent.class)
                .setMaxResults(100).getResultList().stream().map(Incident::new).toList();
        return new Sandbox(plan, zones, devices, store.faults().stream().map(Fault::new).toList(),
                recent, simulation.control(), simulation.readings().stream()
                .filter(r -> ids.contains(r.sensorId())).toList());
    }

    @GetMapping("/sensors")
    List<Device> sensors() { return store.sensors().stream().map(Device::new).toList(); }

    @GetMapping("/sensors/{id}")
    Device sensor(@PathVariable Long id) { return new Device(store.require(Sensor.class, id)); }

    private static void validate(Sensor sensor, Zone zone) {
        if (sensor.label.isBlank() || sensor.label.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Enter a printable sensor label");
        if (sensor.gridX >= zone.gridW || sensor.gridY >= zone.gridH)
            throw new IllegalArgumentException("Tile outside zone");
        if (!Double.isFinite(sensor.warningThreshold) || !Double.isFinite(sensor.criticalThreshold)
                || sensor.warningThreshold >= sensor.criticalThreshold)
            throw new IllegalArgumentException("Warning must be below critical and both must be finite");
    }

    @PostMapping("/sensors")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Device create(@Valid @RequestBody Placement input) {
        store.plan(true);
        var zone = store.require(Zone.class, input.zoneId());
        String unit = switch (input.sensorType()) {
            case TEMP -> "°C";
            case HUMIDITY -> "%";
            case POWER -> "W";
            case COMPRESSOR -> "RPM";
            case DOOR -> "binary";
        };
        var sensor = new Sensor(zone, input.label().strip(), input.sensorType(), input.gridX(), input.gridY(),
                input.warningThreshold(), input.criticalThreshold(), unit, SensorStatus.NORMAL, Instant.now());
        validate(sensor, zone);
        store.em.persist(sensor);
        return new Device(sensor);
    }

    @RequestMapping(path = "/sensors/{id}", method = {RequestMethod.PUT, RequestMethod.PATCH})
    @Transactional
    Device edit(@PathVariable Long id, @Valid @RequestBody Edit input) {
        store.plan(true);
        var s = store.require(Sensor.class, id);
        if (input.label() != null) s.label = input.label().strip();
        if (input.gridX() != null) s.gridX = input.gridX();
        if (input.gridY() != null) s.gridY = input.gridY();
        if (input.warningThreshold() != null) s.warningThreshold = input.warningThreshold();
        if (input.criticalThreshold() != null) s.criticalThreshold = input.criticalThreshold();
        validate(s, org.hibernate.Hibernate.unproxy(s.zone, Zone.class));
        return new Device(s);
    }

    @DeleteMapping("/sensors/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void delete(@PathVariable Long id) {
        store.plan(true);
        var sensor = store.require(Sensor.class, id);
        sensor.gridX = null;
        store.active().stream().filter(e -> e.sensor.getId().equals(id))
                .forEach(e -> Rules.resolve(e, Instant.now()));
    }

    @PostMapping("/simulation/control")
    Control control(@RequestBody Control input) { return simulation.update(input); }

    @PostMapping("/faults/inject")
    @Transactional
    Fault inject(@Valid @RequestBody Injection input) {
        store.plan(true);
        var zone = store.require(Zone.class, input.zoneId());
        if (store.faults().stream().anyMatch(f -> f.zone.getId().equals(zone.id) && f.faultType == input.faultType()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Fault already active in zone");
        SensorType required = switch (input.faultType()) {
            case COOLING_FAILURE -> SensorType.COMPRESSOR;
            case DOOR_STUCK_OPEN -> SensorType.DOOR;
            case POWER_SPIKE -> SensorType.POWER;
            case PACKET_DROP -> null;
        };
        if (store.sensors().stream().noneMatch(s -> s.zone.getId().equals(zone.id)
                && (required == null || s.sensorType == required))) {
            String target = required == null ? "sensor" : required.name().toLowerCase(Locale.ROOT) + " sensor";
            throw new IllegalArgumentException("Choose a zone with a " + target + ".");
        }
        var now = Instant.now();
        var f = new FaultScenario(zone, input.faultType(), Objects.requireNonNullElse(input.severity(),
                Severity.CRITICAL), now, true);
        if (input.durationSeconds() != null) f.expiresAt = now.plusSeconds(input.durationSeconds());
        store.em.persist(f);
        return new Fault(f);
    }

    @PostMapping("/faults/{id}/clear")
    @Transactional
    Fault clear(@PathVariable Long id) {
        store.plan(true);
        var f = store.require(FaultScenario.class, id);
        Simulation.clear(f, Instant.now());
        return new Fault(f);
    }

    @PostMapping("/faults/clear-all")
    @Transactional
    List<Fault> clearAll() {
        store.plan(true);
        var faults = store.faults();
        var now = Instant.now();
        faults.forEach(f -> Simulation.clear(f, now));
        return faults.stream().map(Fault::new).toList();
    }
}
