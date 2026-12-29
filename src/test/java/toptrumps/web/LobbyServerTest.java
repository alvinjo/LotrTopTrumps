package toptrumps.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import toptrumps.lobby.LobbyService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/** Plays against the real server over HTTP and WebSockets, with shortened timings. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "toptrumps.timings.turn=400ms", "toptrumps.timings.reconnect=3s", "toptrumps.timings.reveal=100ms",
        "server.forward-headers-strategy=native", //so tests can pretend to be different people
        "toptrumps.limits.creates-per-minute=100", "toptrumps.limits.joins-per-minute=100",
        "toptrumps.limits.connections-per-address=100",
        "toptrumps.limits.messages-per-second=100"}) //these players act far faster than people
@Timeout(60)
class LobbyServerTest {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private LobbyService lobbies;

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode create(String name, int players, String visibility) throws Exception {
        HttpResponse<String> response = send("POST", "/api/lobbies", """
                {"name":"%s","settings":{"players":%d,"deckId":"lotr","roundLimit":10,"visibility":"%s","allowLow":true}}"""
                .formatted(name, players, visibility));
        assertEquals(201, response.statusCode(), response.body());
        return json.readTree(response.body());
    }

    private JsonNode join(JsonNode seat, String name) throws Exception {
        HttpResponse<String> response = send("POST", "/api/lobbies/" + seat.get("code").asString() + "/players",
                "{\"name\":\"" + name + "\"}");
        assertEquals(201, response.statusCode(), response.body());
        return json.readTree(response.body());
    }

    /** Remembers every message, and picks on its turn if autoPlay is set. */
    private class Browser implements WebSocket.Listener {
        final String you;
        final boolean autoPlay;
        final List<JsonNode> messages = new ArrayList<>();
        final CompletableFuture<Integer> closed = new CompletableFuture<>();
        final WebSocket socket;
        private final StringBuilder partial = new StringBuilder();

        Browser(JsonNode seat, boolean autoPlay) {
            this.you = seat.get("playerId").asString();
            this.autoPlay = autoPlay;
            this.socket = open(this);
            say("{\"type\":\"connect\",\"code\":\"" + seat.get("code").asString()
                    + "\",\"token\":\"" + seat.get("token").asString() + "\"}");
        }

        synchronized void say(String message) {
            socket.sendText(message, true).join();
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                JsonNode message = json.readTree(partial.toString());
                partial.setLength(0);
                synchronized (messages) {
                    messages.add(message);
                    messages.notifyAll();
                }
                if (autoPlay && message.path("game").path("waitingForIds").valueStream().anyMatch(id -> you.equals(id.asString()))) {
                    webSocket.sendText("{\"type\":\"continue\"}", true);
                } else if (autoPlay && you.equals(message.path("game").path("currentPlayerId").asString(""))) {
                    webSocket.sendText("{\"type\":\"pick\",\"attributeId\":\"age\",\"direction\":\"HIGH\"}", true);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int status, String reason) {
            closed.complete(status);
            return null;
        }

        volatile Throwable failed;

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            failed = error;
        }

        JsonNode waitFor(Predicate<JsonNode> wanted) throws InterruptedException {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            synchronized (messages) {
                while (true) {
                    for (JsonNode message : messages) {
                        if (wanted.test(message)) {
                            return message;
                        }
                    }
                    long left = TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime());
                    assertTrue(left > 0, "Never arrived. Closed: " + closed + ", error: " + failed + ", last message: " + (messages.isEmpty() ? "none" : messages.getLast()));
                    messages.wait(left);
                }
            }
        }

        JsonNode waitForPhase(String phase) throws InterruptedException {
            return waitFor(m -> phase.equals(m.path("phase").asString("")));
        }
    }

    private WebSocket open(WebSocket.Listener listener) {
        return HTTP.newWebSocketBuilder().buildAsync(URI.create("ws://localhost:" + port + "/ws"), listener).join();
    }

    @Test
    void severalLobbiesPlayFullGamesAtOnce() throws Exception {
        List<List<Browser>> games = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            int players = 2 + i % 5;
            JsonNode host = create("Host", players, "PRIVATE");
            List<Browser> browsers = new ArrayList<>(List.of(new Browser(host, true)));
            for (int p = 1; p < players; p++) {
                browsers.add(new Browser(join(host, "Player " + p), i % 4 != 0)); //some games rely on the turn timer
            }
            browsers.get(0).waitFor(m -> m.path("players").size() == players
                    && m.path("players").valueStream().allMatch(p -> p.get("connected").asBoolean()));
            games.add(browsers);
        }
        games.forEach(browsers -> browsers.get(0).say("{\"type\":\"start\"}"));
        for (List<Browser> browsers : games) {
            for (Browser browser : browsers) {
                JsonNode end = browser.waitForPhase("FINISHED");
                assertFalse(end.get("game").get("outcome").isNull());
                assertEquals(browser.you, end.get("you").asString());
            }
        }
    }

    @Test
    void browserThatReconnectsCatchesUpButOneThatDoesNotIsDropped() throws Exception {
        JsonNode host = create("Host", 3, "PRIVATE");
        JsonNode second = join(host, "Second");
        Browser hostBrowser = new Browser(host, false);
        Browser secondBrowser = new Browser(second, false);
        new Browser(join(host, "Third"), false).waitForPhase("WAITING");
        hostBrowser.say("{\"type\":\"start\"}");
        secondBrowser.waitForPhase("PLAYING");

        secondBrowser.socket.abort(); //like losing signal
        hostBrowser.waitFor(m -> m.path("players").size() == 3 && !m.path("players").get(1).get("connected").asBoolean()
                && m.path("phase").asString().equals("PLAYING"));
        Browser back = new Browser(second, false);
        assertFalse(back.waitForPhase("PLAYING").get("game").get("yourCard").isNull());

        back.socket.abort();
        hostBrowser.waitFor(m -> m.path("players").size() == 2 && m.path("phase").asString("").equals("PLAYING"));
    }

    @Test
    void publicLobbiesAndDecksAreListed() throws Exception {
        String shown = create("Public host", 2, "PUBLIC").get("code").asString();
        String hidden = create("Private host", 2, "PRIVATE").get("code").asString();
        String list = send("GET", "/api/lobbies", "").body();
        assertTrue(list.contains(shown));
        assertFalse(list.contains(hidden));
        JsonNode deck = json.readTree(send("GET", "/api/decks", "").body()).get(0);
        assertEquals("lotr", deck.get("id").asString());
        assertEquals(6, deck.get("attributes").size());
    }

    private HttpResponse<String> upload(JsonNode seat, String token, byte[] file) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/lobbies/"
                        + seat.get("code").asString() + "/deck"))
                .header("X-Player-Token", token)
                .POST(HttpRequest.BodyPublishers.ofByteArray(file)).build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void quickSettingsChangesDoNotUndoEachOther() throws Exception {
        Browser host = new Browser(create("Alice", 2, "PRIVATE"), false);
        host.say("{\"type\":\"settings\",\"settings\":{\"players\":6}}");
        host.say("{\"type\":\"settings\",\"settings\":{\"roundLimit\":null}}");
        host.say("{\"type\":\"settings\",\"settings\":{\"allowLow\":false}}");
        JsonNode settings = host.waitFor(m -> m.path("settings").path("allowLow").isBoolean()
                && !m.get("settings").get("allowLow").asBoolean()).get("settings");
        assertEquals(6, settings.get("players").asInt());
        assertTrue(settings.get("roundLimit").isNull());
        assertEquals("lotr", settings.get("deckId").asString());
    }

    @Test
    void decksCanBeUploadedAndBadOnesAreExplained() throws Exception {
        JsonNode host = create("Host", 2, "PRIVATE");
        String token = host.get("token").asString();
        byte[] example = Files.readAllBytes(Path.of("frontend/public/example-deck.json"));
        assertEquals(404, upload(host, "guess", example).statusCode());
        assertEquals(204, upload(host, token, example).statusCode());

        Browser browser = new Browser(host, false);
        assertEquals("Example animals", browser.waitForPhase("WAITING").get("deck").get("name").asString());

        HttpResponse<String> bad = upload(host, token, "{\"name\":\"X\"}".getBytes());
        assertEquals(400, bad.statusCode());
        assertEquals(2, json.readTree(bad.body()).get("problems").size());
        HttpResponse<String> tooBig = upload(host, token, new byte[300 * 1024]);
        assertEquals(400, tooBig.statusCode());
        assertTrue(tooBig.body().contains("256 KB"));
    }

    private HttpResponse<String> createFrom(String address) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/lobbies"))
                .header("Content-Type", "application/json").header("X-Forwarded-For", address)
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void oneAddressCannotKeepCreatingLobbies() throws Exception {
        HttpResponse<String> response = null;
        for (int i = 0; i < 110; i++) {
            response = createFrom("2001:db8:1:2::" + Integer.toHexString(i + 1)); //all one home
        }
        assertEquals(429, response.statusCode());
        assertEquals("TOO_MANY", json.readTree(response.body()).get("code").asString());
        assertEquals(400, createFrom("2001:db8:1:3::1").statusCode());
        assertEquals(400, createFrom("203.0.113.5").statusCode());
    }

    @Test
    void oneAddressCannotOpenEndlessConnections() {
        List<WebSocket> sockets = new ArrayList<>();
        ExecutionException refused = assertThrows(ExecutionException.class, () -> {
            for (int i = 0; i < 110; i++) {
                sockets.add(HTTP.newWebSocketBuilder().header("X-Forwarded-For", "203.0.113.9")
                        .buildAsync(URI.create("ws://localhost:" + port + "/ws"), new WebSocket.Listener() {
                        }).get());
            }
        });
        assertInstanceOf(java.net.http.WebSocketHandshakeException.class, refused.getCause());
        assertTrue(sockets.size() >= 100);
        sockets.forEach(WebSocket::abort);
    }

    @Test
    void floodingMessagesClosesTheConnection() throws Exception {
        Browser browser = new Browser(create("Host", 2, "PRIVATE"), false);
        browser.waitForPhase("WAITING");
        try {
            for (int i = 0; i < 2000; i++) {
                browser.say("{\"type\":\"continue\"}");
            }
        } catch (java.util.concurrent.CompletionException e) {
            //closed part way through
        }
        assertEquals(4000, browser.closed.get(5, TimeUnit.SECONDS));
    }

    @Test
    void theSiteWorksBehindAnHttpsProxyAndReportsItsHealth() throws Exception {
        WebSocket socket = HTTP.newWebSocketBuilder().header("Origin", "https://localhost:" + port)
                .header("X-Forwarded-Proto", "https").header("X-Forwarded-Port", String.valueOf(port))
                .buildAsync(URI.create("ws://localhost:" + port + "/ws"), new WebSocket.Listener() {
                }).get(5, TimeUnit.SECONDS);
        socket.abort();
        HttpResponse<String> health = send("GET", "/api/health", "");
        assertEquals("ok", health.body());
        assertTrue(health.headers().firstValue("Content-Security-Policy").isPresent());
    }

    @Test
    void badHttpRequestsGetAClearError() throws Exception {
        assertEquals(400, send("POST", "/api/lobbies", "not json").statusCode());
        assertEquals(400, send("POST", "/api/lobbies", "{}").statusCode());
        HttpResponse<String> missing = send("POST", "/api/lobbies/NOPE22/players", "{\"name\":\"Sam\"}");
        assertEquals(404, missing.statusCode());
        assertEquals("NOT_FOUND", json.readTree(missing.body()).get("code").asString());
        JsonNode host = create("Sam", 2, "PRIVATE");
        assertEquals(409, send("POST", "/api/lobbies/" + host.get("code").asString() + "/players",
                "{\"name\":\"sam\"}").statusCode());
    }

    @Test
    void badSocketMessagesGetAnErrorAndDoNotBreakTheConnection() throws Exception {
        Browser browser = new Browser(create("Host", 2, "PRIVATE"), false);
        browser.waitForPhase("WAITING");
        for (String bad : List.of("not json", "null", "[]", "{}", "{\"type\":\"dance\"}", "{\"type\":\"start\"}",
                "{\"type\":\"settings\"}", "{\"type\":\"pick\"}", "{\"type\":\"pick\",\"direction\":\"SIDEWAYS\"}")) {
            synchronized (browser.messages) {
                browser.messages.clear();
            }
            browser.say(bad);
            browser.waitFor(m -> m.get("type").asString().equals("error"));
        }
        browser.say("{\"type\":\"leave\"}");
        assertEquals(4000, browser.closed.get(5, TimeUnit.SECONDS));
    }

    @Test
    void wrongTokenIsRefused() throws Exception {
        JsonNode seat = create("Host", 2, "PRIVATE");
        Browser intruder = new Browser(json.readTree("""
                {"playerId":"p1","code":"%s","token":"guess"}""".formatted(seat.get("code").asString())), false);
        intruder.waitFor(m -> m.path("code").asString("").equals("NOT_FOUND"));
        assertEquals(4000, intruder.closed.get(5, TimeUnit.SECONDS));
    }

    @Test
    void otherSitesCannotOpenASocket() {
        ExecutionException refused = assertThrows(ExecutionException.class, () -> HTTP.newWebSocketBuilder()
                .header("Origin", "https://evil.example")
                .buildAsync(URI.create("ws://localhost:" + port + "/ws"), new WebSocket.Listener() {
                }).get());
        assertInstanceOf(java.net.http.WebSocketHandshakeException.class, refused.getCause());
    }
}
