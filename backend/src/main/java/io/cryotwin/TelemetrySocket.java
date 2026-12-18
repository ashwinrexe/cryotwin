package io.cryotwin;

import java.util.concurrent.*;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.*;
import tools.jackson.databind.json.JsonMapper;

@Component
class TelemetrySocket extends TextWebSocketHandler {
    private final ConcurrentMap<String, WebSocketSession> clients = new ConcurrentHashMap<>();
    private final JsonMapper json;
    private final ThreadPoolExecutor sends = new ThreadPoolExecutor(2, 4, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128), new ThreadPoolExecutor.DiscardOldestPolicy());

    TelemetrySocket(JsonMapper json) { this.json = json; }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        clients.put(session.getId(), new ConcurrentWebSocketSessionDecorator(session, 4000, 262144));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        clients.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        disconnect(session);
    }

    private void disconnect(WebSocketSession session) {
        clients.remove(session.getId());
        try {
            if (session.isOpen()) session.close(CloseStatus.SERVER_ERROR);
        } catch (Exception ignored) {
            // The peer may already have discarded the transport.
        }
    }

    @TransactionalEventListener
    public void broadcast(Simulation.Completed completed) {
        if (clients.isEmpty()) return;
        var message = new TextMessage(json.writeValueAsString(completed.tick()));
        clients.values().forEach(session -> sends.execute(() -> {
            try {
                if (session.isOpen()) session.sendMessage(message);
                else clients.remove(session.getId());
            } catch (Exception failed) {
                disconnect(session);
            }
        }));
    }

    @PreDestroy
    void stop() {
        sends.shutdownNow();
        clients.values().forEach(this::disconnect);
    }
}
