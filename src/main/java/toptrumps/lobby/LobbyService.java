package toptrumps.lobby;

import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps track of every open lobby. */
@Service
public class LobbyService {

    private static final String CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; //no I, L, O, 0 or 1
    private static final int CODE_LENGTH = 6;

    private final Map<String, Lobby> lobbies = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final DeckCatalog decks;
    private final LobbyTimings timings;
    private final Timers timers;
    private final Limits limits;

    public LobbyService(DeckCatalog decks, LobbyTimings timings, Timers timers, Limits limits) {
        this.decks = decks;
        this.timings = timings;
        this.timers = timers;
        this.limits = limits;
    }

    /** Creates a lobby with this player as the host. */
    public Seat create(String hostName, LobbySettings settings, String address) {
        if (lobbies.size() >= limits.lobbies()) {
            throw new LobbyException(LobbyException.Code.TOO_MANY, "The site is full right now. Try again in a few minutes");
        }
        if (settings == null) {
            throw new LobbyException(LobbyException.Code.INVALID, "The settings are missing");
        }
        Lobby lobby;
        do {
            lobby = new Lobby(newCode(), settings, decks, timings, timers, l -> lobbies.remove(l.code(), l));
        } while (lobbies.putIfAbsent(lobby.code(), lobby) != null);
        try {
            return lobby.join(hostName, address);
        } catch (LobbyException e) {
            lobby.close("Could not create the lobby");
            throw e;
        }
    }

    public Lobby get(String code) {
        Lobby lobby = code == null ? null : lobbies.get(code.strip().toUpperCase(Locale.ROOT));
        if (lobby == null) {
            throw new LobbyException(LobbyException.Code.NOT_FOUND, "That lobby doesn't exist");
        }
        return lobby;
    }

    /** Public lobbies with room for another player. */
    public List<LobbySummary> joinable() {
        return lobbies.values().stream().map(Lobby::summary).flatMap(Optional::stream).toList();
    }

    public int count() {
        return lobbies.size();
    }

    /** How many lobbies have a game going. */
    public long playing() {
        return lobbies.values().stream().filter(Lobby::isPlaying).count();
    }

    private String newCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_LETTERS.charAt(random.nextInt(CODE_LETTERS.length())));
        }
        return code.toString();
    }
}
