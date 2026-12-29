package toptrumps.lobby;

import toptrumps.deck.Attribute;
import toptrumps.deck.Card;
import toptrumps.game.Outcome;
import toptrumps.game.Selection;

import java.util.List;

/**
 * Everything one player is allowed to see. A new one is sent after every change, so a browser that
 * reconnects needs nothing else to catch up.
 */
public record LobbyView(String type, String code, Lobby.Phase phase, String you, String hostId,
                        LobbySettings settings, DeckView deck, List<PlayerView> players, GameView game) {

    public record DeckView(String name, List<Attribute> attributes, int cards) {
    }

    /** @param inGame false if they are out of the current game or joined after it */
    public record PlayerView(String id, String name, boolean connected, boolean inGame, int cards) {
    }

    /**
     * The current game, or the last one once it has finished. Null before the first game.
     *
     * @param currentPlayerId null while a round's cards are being shown and once the game is over
     * @param turnMillisLeft  null whenever currentPlayerId is null
     * @param yourCard        null if you are out
     * @param lastRound       null in the first round
     * @param outcome         null until the game is over
     */
    public record GameView(int roundsPlayed, int maxRounds, String currentPlayerId, Long turnMillisLeft,
                           Card yourCard, int pile, RoundView lastRound, OutcomeView outcome) {
    }

    /** @param winnerId null if the best cards tied */
    public record RoundView(int round, Selection selection, boolean timedOut, String pickedById,
                            List<PlayedCard> cards, String winnerId, List<String> eliminatedIds) {
    }

    /** Has the player's name because they may have left since. */
    public record PlayedCard(String playerId, String name, Card card) {
    }

    /** Has the winner's name because they may have left since. Both are null for a draw. */
    public record OutcomeView(Outcome.Reason reason, String winnerId, String winnerName) {
    }
}
