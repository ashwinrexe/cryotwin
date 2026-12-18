package io.cryotwin;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class Store {
    final EntityManager em;

    Store(EntityManager em) { this.em = em; }

    // Serialize mutations against the single shared sandbox, including scheduled ticks.
    Floorplan plan(boolean lock) {
        var query = em.createQuery("from Floorplan where isSandbox = true order by id", Floorplan.class);
        if (lock) query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        return query.setMaxResults(1).getResultList().stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Sandbox starting"));
    }

    <T> T require(Class<T> type, Long id) {
        var entity = em.find(type, id);
        if (entity == null || entity instanceof Sensor s && s.gridX == null)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, type.getSimpleName() + " not found");
        return entity;
    }

    List<Zone> zones() {
        return em.createQuery("from Zone order by id", Zone.class).getResultList();
    }

    List<Sensor> sensors() {
        return em.createQuery("from Sensor s join fetch s.zone where s.gridX is not null order by s.id",
                Sensor.class).getResultList();
    }

    List<FaultScenario> faults() {
        return em.createQuery("from FaultScenario f join fetch f.zone where f.active = true order by f.id",
                FaultScenario.class).getResultList().stream()
                .map(f -> org.hibernate.Hibernate.unproxy(f, FaultScenario.class)).toList();
    }

    List<IncidentEvent> active() {
        return em.createQuery("from IncidentEvent e left join fetch e.faultScenario where e.state <> RESOLVED",
                IncidentEvent.class).getResultList();
    }
}
