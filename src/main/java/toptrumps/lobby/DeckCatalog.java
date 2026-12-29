package toptrumps.lobby;

import org.springframework.stereotype.Component;
import toptrumps.deck.Deck;
import toptrumps.deck.DeckLoader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The built-in decks. To add one, put it in src/main/resources/decks and list its id here. */
@Component
public class DeckCatalog {

    private static final List<String> IDS = List.of("lotr");

    private final Map<String, Deck> decks = new LinkedHashMap<>();

    public DeckCatalog() {
        IDS.forEach(id -> decks.put(id, DeckLoader.builtIn(id)));
    }

    public Map<String, Deck> all() {
        return Map.copyOf(decks);
    }

    public Deck get(String id) {
        Deck deck = id == null ? null : decks.get(id);
        if (deck == null) {
            throw new LobbyException(LobbyException.Code.INVALID, "That deck does not exist");
        }
        return deck;
    }
}
