package io.cryotwin;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static io.cryotwin.Api.*;

@RestController
@RequestMapping("/api")
@Transactional(readOnly = true)
class HistoryController {
    private final Store store;

    HistoryController(Store store) { this.store = store; }

    @GetMapping("/incidents")
    List<Incident> incidents(@RequestParam(required = false) IncidentState state,
                             @RequestParam(required = false) Severity severity) {
        var hql = "from IncidentEvent where 1=1"
                + (state == null ? "" : " and state = :state")
                + (severity == null ? "" : " and severity = :severity")
                + " order by createdAt desc, id desc";
        var query = store.em.createQuery(hql, IncidentEvent.class);
        if (state != null) query.setParameter("state", state);
        if (severity != null) query.setParameter("severity", severity);
        return query.getResultList().stream().map(Incident::new).toList();
    }

    @PostMapping("/incidents/{id}/acknowledge")
    @Transactional
    Incident acknowledge(@PathVariable Long id) {
        store.plan(true);
        var e = store.require(IncidentEvent.class, id);
        if (e.state == IncidentState.RESOLVED)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Incident already resolved");
        if (e.state == IncidentState.OPEN) {
            e.state = IncidentState.ACKNOWLEDGED;
            e.acknowledgedAt = Instant.now();
        }
        return new Incident(e);
    }

    private static String cell(Object value) {
        if (value == null) return "";
        if (!(value instanceof String text)) return value.toString();
        if (text.stripLeading().matches("(?s)^[=+@-].*")) text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    @GetMapping(value = "/incidents/export.csv", produces = "text/csv;charset=UTF-8")
    ResponseEntity<String> export(@RequestParam(required = false) IncidentState state,
                                  @RequestParam(required = false) Severity severity) {
        var csv = new StringBuilder("id,zone_id,sensor_id,fault_scenario_id,severity,state,message,"
                + "triggered_value,created_at,acknowledged_at,resolved_at\r\n");
        for (var e : incidents(state, severity)) {
            csv.append(Arrays.stream(new Object[]{e.id(), e.zoneId(), e.sensorId(), e.faultScenarioId(),
                    e.severity(), e.state(), e.message(), e.triggeredValue(), e.createdAt(),
                    e.acknowledgedAt(), e.resolvedAt()}).map(HistoryController::cell)
                    .collect(Collectors.joining(","))).append("\r\n");
        }
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=cryotwin-incidents.csv").body(csv.toString());
    }

    @GetMapping("/replay")
    Replay replay(@RequestParam Instant from, @RequestParam Instant to,
                  @RequestParam(required = false) Long zoneId) {
        if (!from.isBefore(to) || Duration.between(from, to).compareTo(Duration.ofHours(1)) > 0)
            throw new IllegalArgumentException("Choose an increasing window of at most one hour");
        if (zoneId != null) store.require(Zone.class, zoneId);
        var samples = store.em.createQuery("""
                from TelemetryReading r join fetch r.sensor where r.recordedAt between :start and :end
                """ + (zoneId == null ? "" : " and r.sensor.zone.id = :zone")
                + " order by r.recordedAt, r.sensor.id", TelemetryReading.class)
                .setParameter("start", from).setParameter("end", to);
        var markers = store.em.createQuery("""
                from IncidentEvent e where e.createdAt <= :end and (e.resolvedAt is null or e.resolvedAt >= :start)
                """ + (zoneId == null ? "" : " and e.zone.id = :zone")
                + " order by e.createdAt, e.id", IncidentEvent.class)
                .setParameter("start", from).setParameter("end", to);
        if (zoneId != null) {
            samples.setParameter("zone", zoneId);
            markers.setParameter("zone", zoneId);
        }
        var frames = new LinkedHashMap<Instant, List<Sample>>();
        // Send configuration changes only. Per-tick status lives in the samples.
        var configurations = new ArrayList<Configuration>();
        var previous = new HashMap<Long, Configuration>();
        try (var stream = samples.getResultStream()) {
            stream.forEach(r -> {
                frames.computeIfAbsent(r.recordedAt, key -> new ArrayList<>()).add(new Sample(r));
                var s = r.sensor;
                boolean legacy = r.recordedX == null;
                var device = new Device(s.id, s.zone.getId(), legacy ? s.label : r.recordedLabel, s.sensorType,
                        legacy ? Objects.requireNonNullElse(s.gridX, 0) : r.recordedX,
                        legacy ? s.gridY : r.recordedY,
                        legacy ? s.warningThreshold : r.recordedWarning,
                        legacy ? s.criticalThreshold : r.recordedCritical, s.unit, SensorStatus.NORMAL);
                var prior = previous.get(s.id);
                if (prior == null || prior.estimated() != legacy || !device.equals(prior.sensor())) {
                    var version = new Configuration(r.recordedAt, device, legacy);
                    configurations.add(version);
                    previous.put(s.id, version);
                }
            });
        }
        return new Replay(frames.entrySet().stream().map(e -> new Frame(e.getKey(), e.getValue())).toList(),
                markers.getResultList().stream().map(Incident::new).toList(), configurations);
    }
}
