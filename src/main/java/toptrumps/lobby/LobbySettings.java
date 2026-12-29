package toptrumps.lobby;

import toptrumps.game.Game;

import java.util.Set;

/**
 * @param players    how many players the lobby has room for
 * @param deckId     a built-in deck, or {@link #UPLOADED_DECK}
 * @param roundLimit null for no limit, though games still end at {@link Game#MAX_ROUNDS}
 * @param allowLow   whether players can pick lowest wins, or the highest always wins
 */
public record LobbySettings(int players, String deckId, Integer roundLimit, Visibility visibility,
                            boolean allowLow) {

    /** The deck the host uploaded to this lobby. */
    public static final String UPLOADED_DECK = "uploaded";

    private static final Set<Integer> ROUND_LIMITS = Set.of(10, 20, 30);

    void validate() {
        if (players < Game.MIN_PLAYERS || players > Game.MAX_PLAYERS) {
            throw invalid("Choose " + Game.MIN_PLAYERS + " to " + Game.MAX_PLAYERS + " players");
        }
        if (roundLimit != null && !ROUND_LIMITS.contains(roundLimit)) {
            throw invalid("The round limit must be 10, 20, 30 or none");
        }
        if (visibility == null) {
            throw invalid("Choose a public or private lobby");
        }
        if (visibility == Visibility.PUBLIC && UPLOADED_DECK.equals(deckId)) {
            throw invalid("Uploaded decks can only be used in private lobbies");
        }
    }

    LobbySettings withUploadedDeck() {
        return new LobbySettings(players, UPLOADED_DECK, roundLimit, visibility, allowLow);
    }

    int maxRounds() {
        return roundLimit == null ? Game.MAX_ROUNDS : roundLimit;
    }

    private static LobbyException invalid(String message) {
        return new LobbyException(LobbyException.Code.INVALID, message);
    }
}
