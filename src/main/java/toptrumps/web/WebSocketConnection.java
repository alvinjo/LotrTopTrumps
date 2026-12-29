package toptrumps.web;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import toptrumps.lobby.Connection;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Sends messages from a queue on its own virtual thread, so one player's slow connection never
 * holds up their lobby.
 */
class WebSocketConnection implements Connection {

    static final int CLOSED_BY_SERVER = 4000; //tells the browser not to reconnect
    private static final int MAX_QUEUED = 100;

    private final WebSocketSession session;
    private final ObjectMapper json;
    private final BlockingQueue<Outgoing> queue = new LinkedBlockingQueue<>(MAX_QUEUED);
    private final Thread sender;

    private sealed interface Outgoing {
    }

    private record Message(WebSocketMessage<?> message) implements Outgoing {
    }

    private record Close(CloseStatus status) implements Outgoing {
    }

    WebSocketConnection(WebSocketSession session, ObjectMapper json) {
        this.session = session;
        this.json = json;
        this.sender = Thread.startVirtualThread(this::sendQueued);
    }

    @Override
    public void send(Object message) {
        add(new Message(new TextMessage(json.writeValueAsString(message))));
    }

    void ping() {
        add(new Message(new PingMessage()));
    }

    @Override
    public void close(String reason) {
        add(new Close(new CloseStatus(CLOSED_BY_SERVER, reason)));
    }

    /** Closes without sending what is queued. The browser may reconnect. */
    void drop() {
        sender.interrupt();
        Thread.startVirtualThread(() -> closeSession(CloseStatus.SESSION_NOT_RELIABLE));
    }

    /** Must be called once the session has closed. */
    void stop() {
        sender.interrupt();
    }

    private void add(Outgoing outgoing) {
        if (!queue.offer(outgoing)) {
            drop();
        }
    }

    private void sendQueued() {
        try {
            while (true) {
                switch (queue.take()) {
                    case Message m -> session.sendMessage(m.message());
                    case Close c -> {
                        closeSession(c.status());
                        return;
                    }
                }
            }
        } catch (InterruptedException e) {
            //the session has closed
        } catch (IOException | IllegalStateException e) {
            closeSession(CloseStatus.SESSION_NOT_RELIABLE);
        }
    }

    private void closeSession(CloseStatus status) {
        try {
            session.close(status);
        } catch (IOException | IllegalStateException e) {
            //already gone
        }
    }
}
