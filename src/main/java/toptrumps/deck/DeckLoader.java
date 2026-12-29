package toptrumps.deck;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

public final class DeckLoader {

    private static final Gson GSON = new Gson();

    private DeckLoader() {
    }

    /** Loads a built-in deck, e.g. "lotr" for src/main/resources/decks/lotr.json. */
    public static Deck builtIn(String id) {
        InputStream file = DeckLoader.class.getResourceAsStream("/decks/" + id + ".json");
        if (file == null) {
            throw new IllegalArgumentException("There is no built-in deck called " + id);
        }
        try (Reader reader = new InputStreamReader(file, StandardCharsets.UTF_8)) {
            return read(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Throws IllegalArgumentException if the deck is not valid. */
    public static Deck read(Reader json) {
        Deck deck;
        try {
            deck = GSON.fromJson(json, Deck.class);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("The deck is not in the right format", e);
        } catch (RuntimeException e) { //Gson wraps errors thrown by the records' own checks
            throw e.getCause() instanceof IllegalArgumentException cause ? cause : e;
        }
        if (deck == null) {
            throw new IllegalArgumentException("The deck is empty");
        }
        return deck;
    }
}
