package toptrumps.lobby;

import toptrumps.game.Game;

import java.util.Set;

/**
 * @param players    how many players the lobby has room for
 * @param roundLimit null for no limit, though games still end at {@link Game#MAX_ROUNDS}
 * @param allowLow   whether players can pick lowest wins, or the highest always wins
 */
public record LobbySettings(int players, String deckId, Integer roundLimit, Visibility visibility,
                            boolean allowLow) {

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
    }

    int maxRounds() {
        return roundLimit == null ? Game.MAX_ROUNDS : roundLimit;
    }

    private static LobbyException invalid(String message) {
        return new LobbyException(LobbyException.Code.INVALID, message);
    }
}
