package toptrumps.lobby;

import toptrumps.deck.Attribute;
import toptrumps.deck.Card;
import toptrumps.game.Outcome;
import toptrumps.game.Selection;

import java.util.List;

/**
 * Everything one player is allowed to see. A new one is sent after every change, so a browser that
 * reconnects needs nothing else to catch up.
 *
 * @param uploadedDeck the name of the deck the host has uploaded, even if it isn't chosen, or null
 */
public record LobbyView(String type, String code, Lobby.Phase phase, String you, String hostId,
                        LobbySettings settings, DeckView deck, String uploadedDeck, List<PlayerView> players, GameView game) {

    /** @param version changes whenever the cards might have */
    public record DeckView(int version, String name, List<Attribute> attributes, int cards) {
    }

    /** @param inGame false if they are out of the current game or joined after it */
    public record PlayerView(String id, String name, boolean connected, boolean inGame, int cards) {
    }

    /**
     * The current game, or the last one once it has finished. Null before the first game.
     *
     * @param attributes      of the deck being played, as the host may have chosen another since
     * @param currentPlayerId null while a round's cards are being shown and once the game is over
     * @param waitingForIds   who still has to press continue while a round's cards are being shown
     * @param millisLeft      until a random pick is made or the game continues by itself, or null once
     *                        the game is over
     * @param yourCard        null if you are out
     * @param lastRound       null in the first round
     * @param outcome         null until the game is over
     */
    public record GameView(List<Attribute> attributes, int roundsPlayed, int maxRounds, String currentPlayerId, List<String> waitingForIds,
                           Long millisLeft, Card yourCard, int pile, RoundView lastRound, OutcomeView outcome) {
    }

    /** @param winnerId null if the best cards tied */
    public record RoundView(int round, Selection selection, boolean timedOut, String pickedById,
                            List<PlayedCard> cards, String winnerId, List<String> eliminatedIds) {
    }

    /** Has the player's name because they may have left since. */
    public record PlayedCard(String playerId, String name, Card card) {
    }

    /**
     * @param winnerId  null for a draw
     * @param standings everyone who started the game, most cards first
     */
    public record OutcomeView(Outcome.Reason reason, String winnerId, List<Standing> standings) {
    }

    /** Has the player's name because they may have left. */
    public record Standing(String playerId, String name, int cards) {
    }
}
