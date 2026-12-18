package io.cryotwin;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import static io.cryotwin.Api.*;

@Service
class Simulation {
    private final Store store;
    private final ApplicationEventPublisher publisher;
    private volatile Control control;
    private volatile State state = new State(Map.of(), Map.of(), List.of());

    record State(Map<Long, Physics.Climate> climates, Map<Long, Rules.Streak> streaks, List<Sample> readings) {}
    record Completed(State state, Tick tick) {}

    Simulation(Store store, ApplicationEventPublisher publisher,
               @Value("${cryotwin.paused:false}") boolean paused) {
        this.store = store;
        this.publisher = publisher;
        control = new Control(paused, 1);
    }

    Control control() { return control; }
    List<Sample> readings() { return state.readings; }

    synchronized Control update(Control request) {
        if (request.paused() == null && request.speed() == null)
            throw new IllegalArgumentException("Supply paused or speed");
        int speed = request.speed() == null ? control.speed() : request.speed();
        if (!Set.of(1, 2, 5).contains(speed)) throw new IllegalArgumentException("Speed must be 1, 2 or 5");
        control = new Control(request.paused() == null ? control.paused() : request.paused(), speed);
        return control;
    }

    static void clear(FaultScenario f, Instant now) {
        if (f.active) {
            f.active = false;
            f.endedAt = now;
        }
    }

    @Scheduled(fixedRate = 1000, initialDelay = 1000)
    @Transactional
    public void tick() {
        var settings = control;
        store.plan(true);
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var faults = new ArrayList<>(store.faults());
        faults.removeIf(f -> {
            if (f.expiresAt == null || f.expiresAt.isAfter(now)) return false;
            clear(f, now);
            return true;
        });
        var active = faults.stream().map(Fault::new).toList();
        if (settings.paused()) {
            publisher.publishEvent(new Completed(state, new Tick(now, settings, List.of(), List.of(), active)));
            return;
        }
        var climates = new HashMap<Long, Physics.Climate>();
        for (var z : store.zones()) {
            var prior = state.climates.getOrDefault(z.id, new Physics.Climate(0, 0));
            climates.put(z.id, Physics.advance(z, prior, faults, settings.speed()));
        }
        var streaks = new HashMap<Long, Rules.Streak>();
        var readings = new ArrayList<Sample>();
        var changes = new ArrayList<Incident>();
        var batch = new ArrayList<TelemetryReading>();
        var sensors = store.sensors();
        var open = store.active();
        for (var sensor : sensors) {
            var signal = Physics.sample(sensor, climates.get(sensor.zone.getId()), faults);
            var result = Rules.evaluate(sensor, signal, state.streaks.get(sensor.id), open, now);
            streaks.put(sensor.id, result.streak());
            for (var incident : result.changes()) {
                if (incident.id == null) store.em.persist(incident);
                changes.add(new Incident(incident));
            }
            var cause = signal.cause();
            var reading = new TelemetryReading(sensor, signal.value(), cause == null ? null : cause.faultType, now);
            batch.add(reading);
            readings.add(new Sample(reading));
        }
        writeReadings(batch);
        publisher.publishEvent(new Completed(new State(climates, streaks, readings),
                new Tick(now, settings, readings, changes, active)));
    }

    // Identity inserts normally require one round trip per sensor. We never need generated reading IDs.
    private void writeReadings(List<TelemetryReading> batch) {
        store.em.unwrap(org.hibernate.Session.class).doWork(connection -> {
            try (var stmt = connection.prepareStatement("""
                    insert into telemetry_readings
                    (sensor_id, value, is_dropped, fault_context, recorded_at, status,
                     recorded_x, recorded_y, recorded_label, recorded_warning, recorded_critical)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                for (var r : batch) {
                    stmt.setLong(1, r.sensor.getId());
                    stmt.setObject(2, r.value, java.sql.Types.DOUBLE);
                    stmt.setBoolean(3, r.isDropped);
                    stmt.setString(4, r.faultContext == null ? null : r.faultContext.name());
                    stmt.setObject(5, r.recordedAt.atOffset(java.time.ZoneOffset.UTC));
                    stmt.setString(6, r.status.name());
                    stmt.setInt(7, r.recordedX);
                    stmt.setInt(8, r.recordedY);
                    stmt.setString(9, r.recordedLabel);
                    stmt.setDouble(10, r.recordedWarning);
                    stmt.setDouble(11, r.recordedCritical);
                    stmt.addBatch();
                }
                stmt.executeBatch();
            }
        });
    }

    @TransactionalEventListener
    public void committed(Completed completed) {
        state = completed.state;
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    @Transactional
    public void cleanup() {
        store.em.createQuery("delete from TelemetryReading where recordedAt < :cutoff")
                .setParameter("cutoff", Instant.now().minus(60, ChronoUnit.MINUTES)).executeUpdate();
    }
}
