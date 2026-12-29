package toptrumps.web;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import toptrumps.game.Direction;
import toptrumps.game.Selection;
import toptrumps.lobby.Limits;
import toptrumps.lobby.Lobby;
import toptrumps.lobby.LobbyException;
import toptrumps.lobby.LobbyService;
import toptrumps.lobby.LobbySettings;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Passes messages from browsers to their lobbies. The first message must be "connect", with the
 * lobby code and the token given when joining.
 */
@Component
class LobbySocketHandler extends TextWebSocketHandler {

    private static final String ADDRESS = "address";
    private static final long PING_EVERY_MILLIS = 10_000;
    private static final long SILENT_AFTER_MILLIS = 25_000;

    /**
     * Fields that a message type doesn't use are null.
     *
     * @param settings only the ones to change
     */
    record ClientMessage(String type, String code, String token, String attributeId, Direction direction,
                         JsonNode settings, String playerId) {
    }

    private static class Client {
        private final WebSocketConnection connection;
        private final String address;
        private final RateLimiter.Allowance messages;
        private volatile boolean flooded = false;
        private volatile long lastHeard = System.nanoTime();
        private Lobby lobby; //null until connected to a lobby
        private String token;
        private boolean disconnected = false;

        private Client(WebSocketConnection connection, String address, int messagesPerSecond) {
            this.connection = connection;
            this.address = address;
            this.messages = new RateLimiter.Allowance(messagesPerSecond * 3, messagesPerSecond);
        }

        /** Does nothing if the connection has closed, as the lobby would never be told. */
        private synchronized void connect(Lobby lobby, String token) {
            if (!disconnected) {
                lobby.connect(token, connection);
                this.lobby = lobby;
                this.token = token;
            }
        }

        private synchronized Lobby lobby() {
            return lobby;
        }

        private synchronized void disconnected() {
            disconnected = true;
            if (lobby != null) {
                lobby.disconnected(token, connection);
            }
        }
    }

    private final Map<String, Client> clients = new ConcurrentHashMap<>();
    private final LobbyService lobbies;
    private final ObjectMapper json;
    private final Limits limits;

    LobbySocketHandler(LobbyService lobbies, ObjectMapper json, Limits limits) {
        this.limits = limits;
        this.lobbies = lobbies;
        this.json = json;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        clients.put(session.getId(), new Client(new WebSocketConnection(session, json),
                (String) session.getAttributes().get(ADDRESS), limits.messagesPerSecond()));
    }

    /** Remembers where a connection is from, or refuses it if there are too many. */
    boolean accept(String address, Map<String, Object> attributes) {
        attributes.put(ADDRESS, address);
        return clients.size() < limits.connections()
                && clients.values().stream().filter(c -> c.address.equals(address)).count() < limits.connectionsPerAddress();
    }

    int count() {
        return clients.size();
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Client client = clients.remove(session.getId());
        if (client != null) {
            client.connection.stop();
            client.disconnected();
        }
    }

    @Override
    protected void handlePongMessage(WebSocketSession session, PongMessage message) {
        Client client = clients.get(session.getId());
        if (client != null) {
            client.lastHeard = System.nanoTime();
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage text) {
        Client client = clients.get(session.getId());
        if (client == null || client.flooded) {
            return;
        }
        if (!client.messages.take()) {
            client.flooded = true;
            client.connection.close("Too many messages were sent");
            return;
        }
        client.lastHeard = System.nanoTime();
        try {
            handle(client, json.readValue(text.getPayload(), ClientMessage.class));
        } catch (LobbyException e) {
            client.connection.send(ErrorMessage.of(e));
        } catch (JacksonException e) {
            client.connection.send(ErrorMessage.unreadable());
        }
    }

    private void handle(Client client, ClientMessage message) {
        if (message == null || message.type() == null) {
            throw unknownMessage();
        }
        if (message.type().equals("connect")) {
            connect(client, message);
            return;
        }
        Lobby lobby = client.lobby();
        if (lobby == null) {
            throw new LobbyException(LobbyException.Code.INVALID, "Connect to a lobby first");
        }
        switch (message.type()) {
            case "settings" -> lobby.changeSettings(client.token, current -> merge(current, message.settings()));
            case "start" -> lobby.start(client.token);
            case "pick" -> lobby.pick(client.token, new Selection(message.attributeId(), message.direction()));
            case "continue" -> lobby.continueGame(client.token);
            case "kick" -> lobby.kick(client.token, message.playerId());
            case "leave" -> lobby.leave(client.token);
            default -> throw unknownMessage();
        }
    }

    private LobbySettings merge(LobbySettings current, JsonNode changes) {
        if (!(changes instanceof ObjectNode fields)) {
            throw new LobbyException(LobbyException.Code.INVALID, "The settings are missing");
        }
        ObjectNode merged = json.valueToTree(current);
        merged.setAll(fields);
        return json.treeToValue(merged, LobbySettings.class);
    }

    private void connect(Client client, ClientMessage message) {
        if (client.lobby() != null) {
            throw new LobbyException(LobbyException.Code.INVALID, "Already connected to a lobby");
        }
        try {
            client.connect(lobbies.get(message.code()), message.token());
        } catch (LobbyException e) {
            client.connection.send(ErrorMessage.of(e));
            client.connection.close(e.getMessage());
        }
    }

    private static LobbyException unknownMessage() {
        return new LobbyException(LobbyException.Code.INVALID, "Unknown message");
    }

    /** Finds connections that died without closing, such as a phone losing signal. */
    @Scheduled(fixedDelay = PING_EVERY_MILLIS)
    void checkConnections() {
        long now = System.nanoTime();
        clients.values().forEach(client -> {
            long silentMillis = (now - client.lastHeard) / 1_000_000;
            if (silentMillis > SILENT_AFTER_MILLIS || (client.lobby() == null && silentMillis > PING_EVERY_MILLIS)) {
                client.disconnected();
                client.connection.drop();
            } else if (client.lobby() != null) {
                client.connection.ping();
            }
        });
    }
}
