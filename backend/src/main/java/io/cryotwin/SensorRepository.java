package io.cryotwin;

import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SensorRepository extends JpaRepository<Sensor, Long> {
    @Override
    @EntityGraph(attributePaths = "zone")
    List<Sensor> findAll();
}
