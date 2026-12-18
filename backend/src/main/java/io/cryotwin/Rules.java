package io.cryotwin;

import java.time.Instant;
import java.util.List;
import java.util.ArrayList;

import static io.cryotwin.SensorStatus.*;

final class Rules {
    record Streak(FaultType context, int breaches, int critical, int missed) {}
    record Result(Streak streak, List<IncidentEvent> changes) {}

    static IncidentEvent resolve(IncidentEvent e, Instant now) {
        e.state = IncidentState.RESOLVED;
        e.resolvedAt = now;
        return e;
    }

    static Result evaluate(Sensor s, Physics.Signal signal, Streak previous,
                           List<IncidentEvent> active, Instant now) {
        var cause = signal.cause();
        FaultType context = cause == null ? null : cause.faultType;
        Double value = signal.value();
        boolean missing = value == null;
        boolean stalled = !missing && s.sensorType == SensorType.COMPRESSOR && value == 0;
        boolean high = !missing && (stalled || value >= s.warningThreshold);
        boolean severe = !missing && (stalled || value >= s.criticalThreshold);
        if (previous == null || previous.context != context)
            previous = new Streak(context, 0, 0, 0);
        var next = new Streak(context, high ? previous.breaches + 1 : 0,
                severe ? previous.critical + 1 : 0, missing ? previous.missed + 1 : 0);

        var changes = new ArrayList<IncidentEvent>();
        var events = active.stream().filter(e -> e.sensor.getId().equals(s.getId())).toList();
        // A received packet ends an outage even if its temperature is still unsafe.
        if (!missing) {
            events.stream().filter(e -> contextOf(e) == FaultType.PACKET_DROP)
                    .forEach(e -> changes.add(resolve(e, now)));
            events = events.stream().filter(e -> e.state != IncidentState.RESOLVED).toList();
        }
        var existing = events.stream().filter(e -> contextOf(e) == context).findFirst().orElse(null);
        // During thermal recovery retain the original incident until the safe boundary.
        if (context == null && existing == null && !events.isEmpty()) existing = events.getFirst();
        double margin = Math.min((s.criticalThreshold - s.warningThreshold) * 0.1,
                Math.max(0.1, Math.abs(s.warningThreshold) * 0.05));
        if (s.warningThreshold > 0) margin = Math.min(margin, s.warningThreshold / 2);
        boolean safe = !missing && !stalled && value <= s.warningThreshold - margin;
        if (safe) {
            s.status = NORMAL;
            events.forEach(e -> changes.add(resolve(e, now)));
            return new Result(next, changes);
        }

        SensorStatus target = next.missed >= 3 ? OFFLINE : next.critical >= 3 ? CRITICAL
                : next.breaches >= 3 ? WARNING : NORMAL;
        if (target == NORMAL) {
            if (events.isEmpty()) s.status = NORMAL;
            else if (!missing && s.status == OFFLINE)
                s.status = events.stream().anyMatch(e -> e.severity == Severity.CRITICAL) ? CRITICAL : WARNING;
            return new Result(next, changes);
        }
        s.status = target;
        Severity severity = target == WARNING ? Severity.WARNING : Severity.CRITICAL;
        if (existing != null) {
            if (existing.severity == severity || severity == Severity.WARNING) return new Result(next, changes);
            existing.escalatedAt = now;
            existing.warningMessage = existing.message;
            existing.warningAcknowledgedAt = existing.acknowledgedAt;
            existing.severity = severity;
            existing.triggeredValue = value;
            existing.message = message(s, stalled);
            existing.state = IncidentState.OPEN;
            existing.acknowledgedAt = null;
            changes.add(existing);
            return new Result(next, changes);
        }
        var event = new IncidentEvent(s.zone, s, severity, IncidentState.OPEN, message(s, stalled), now);
        event.faultScenario = cause;
        event.triggeredValue = value;
        changes.add(event);
        return new Result(next, changes);
    }

    private static FaultType contextOf(IncidentEvent event) {
        return event.faultScenario == null ? null : event.faultScenario.faultType;
    }

    private static String message(Sensor s, boolean stalled) {
        return s.label + switch (s.status) {
            case OFFLINE -> " — three missed packets";
            case CRITICAL -> stalled ? " — compressor stopped" : " — critical threshold exceeded";
            default -> " — warning threshold exceeded";
        };
    }
}
