package toptrumps.game;

import toptrumps.deck.Card;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What happened in a round.
 *
 * @param cards      the card each player had on top, in seat order
 * @param winner     empty if the best cards tied and everything went to the pile
 * @param eliminated players who ran out of cards in this round
 */
public record RoundResult(int round, Selection selection, Map<String, Card> cards,
                          Optional<String> winner, List<String> eliminated) {
}
