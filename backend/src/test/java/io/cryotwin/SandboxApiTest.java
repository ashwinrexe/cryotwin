package io.cryotwin;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.DriverManager;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"cryotwin.scheduling=false", "spring.datasource.url=jdbc:h2:mem:api;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=VALUE"})
@ActiveProfiles("dev")
class SandboxApiTest {
    @Value("${local.server.port}") int port;
    @Autowired Simulation simulation;
    @Autowired JsonMapper json;
    @Autowired TelemetryReadingRepository readings;
    private final HttpClient client = HttpClient.newHttpClient();

    private String request(String method, String path, String body, int status) throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/" + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body)).build();
        var res = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(res.statusCode()).as("%s %s", path, res.body()).isEqualTo(status);
        return res.body();
    }

    @Test
    void coolingFailureSurvivesConnectionRotation(@Autowired HikariDataSource pool) throws Exception {
        // Keep the in-memory database alive while retiring the schema creation session.
        try (var keeper = DriverManager.getConnection(pool.getJdbcUrl(), pool.getUsername(), pool.getPassword())) {
            pool.getHikariPoolMXBean().softEvictConnections();
            var fault = json.readValue(request("POST", "faults/inject", """
                    {"zoneId":1,"faultType":"COOLING_FAILURE"}
                    """, 200), Api.Fault.class);
            assertThat(fault.active()).isTrue();
            request("POST", "faults/" + fault.id() + "/clear", "", 200);
        }
    }

    @Test
    void committedTicksReachSocketHistoryAndCsv() throws Exception {
        var messages = new LinkedBlockingQueue<String>();
        var socket = client.newWebSocketBuilder().header("Origin", "http://localhost:5173")
                .buildAsync(URI.create("ws://localhost:" + port + "/ws/telemetry"), new WebSocket.Listener() {
                    private final StringBuilder buffer = new StringBuilder();
                    public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
                        buffer.append(data);
                        if (last) {
                            messages.add(buffer.toString());
                            buffer.setLength(0);
                        }
                        ws.request(1);
                        return null;
                    }
                }).get(5, TimeUnit.SECONDS);
        var start = Instant.now().minusSeconds(1);
        request("POST", "faults/inject", """
                {"zoneId":1,"faultType":"POWER_SPIKE"}
                """, 200);
        for (int i = 0; i < 4; i++) {
            simulation.tick();
            var frame = json.readValue(messages.poll(5, TimeUnit.SECONDS), Api.Tick.class);
            assertThat(frame.readings()).hasSize(16);
            assertThat(frame.incidents()).hasSize(i == 2 ? 1 : 0);
        }
        var events = json.readValue(request("GET", "incidents?severity=CRITICAL&state=OPEN", "", 200),
                Api.Incident[].class);
        assertThat(events).hasSize(1);
        request("POST", "incidents/" + events[0].id() + "/acknowledge", "", 200);
        assertThat(request("GET", "incidents/export.csv", "", 200)).contains("ACKNOWLEDGED");
        assertThat(request("GET", "sandbox", "", 200)).contains("POWER_SPIKE");
        request("POST", "faults/clear-all", "", 200);
        simulation.tick();
        assertThat(messages.poll(5, TimeUnit.SECONDS)).contains("RESOLVED");
        var replay = json.readValue(request("GET", "replay?from=" + start + "&to=" + Instant.now()
                + "&zoneId=1", "", 200), Api.Replay.class);
        assertThat(replay.frames()).hasSize(5).allSatisfy(f -> assertThat(f.readings()).hasSize(5));
        assertThat(replay.incidents()).hasSize(1);
        socket.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();
    }

    @Test
    void sensorLifecycleAndValidation() throws Exception {
        String body = """
                {"zoneId":2,"label":"Probe","sensorType":"TEMP","gridX":0,"gridY":0,
                 "warningThreshold":5,"criticalThreshold":8}
                """;
        var created = json.readValue(request("POST", "sensors", body, 201), Api.Device.class);
        String path = "sensors/" + created.id();
        request("POST", "sensors", body, 409);
        request("PATCH", path, "{\"gridX\":12}", 400);
        request("PATCH", path, "{\"warningThreshold\":9}", 400);
        request("PATCH", path, "{\"gridX\":1,\"warningThreshold\":6}", 200);
        assertThat(json.readValue(request("GET", path, "", 200), Api.Device.class).gridX()).isOne();
        request("DELETE", path, "", 204);
        request("GET", path, "", 404);
        request("POST", "simulation/control", "{\"speed\":3}", 400);
        request("POST", "faults/inject", "{}", 400);
    }

    @Test
    void rejectsFaultsWithoutMatchingSensors() throws Exception {
        request("POST", "faults/inject", """
                {"zoneId":3,"faultType":"POWER_SPIKE"}
                """, 400);
        request("POST", "faults/inject", """
                {"zoneId":3,"faultType":"COOLING_FAILURE"}
                """, 400);
        request("POST", "faults/inject", """
                {"zoneId":4,"faultType":"DOOR_STUCK_OPEN"}
                """, 400);
    }

    @Test
    void pauseAndRetention() throws Exception {
        request("POST", "simulation/control", "{\"paused\":true,\"speed\":5}", 200);
        try {
            long count = readings.count();
            simulation.tick();
            assertThat(readings.count()).isEqualTo(count);
            var sensor = new Sensor();
            sensor.id = 1L;
            sensor.status = SensorStatus.NORMAL;
            readings.save(new TelemetryReading(sensor, -20.0, null, Instant.now().minusSeconds(3700)));
            simulation.cleanup();
            assertThat(readings.count()).isEqualTo(count);
        } finally {
            request("POST", "simulation/control", "{\"paused\":false,\"speed\":1}", 200);
        }
    }
}
