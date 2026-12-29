package toptrumps.game;

import toptrumps.deck.Card;
import toptrumps.deck.Deck;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * The rules of one game. Players are identified by ids chosen by the caller.
 * Not thread safe: callers must make sure only one thread uses a game at a time.
 */
public class Game {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 6;
    public static final int MAX_ROUNDS = 200;

    private final Deck deck;
    private final int roundLimit;
    private final boolean allowLow;
    private final List<String> seats;
    private final Map<String, Deque<Card>> hands = new LinkedHashMap<>(); //only players still in the game
    private final List<Card> pile = new ArrayList<>();
    private String currentPlayer;
    private int roundsPlayed = 0;
    private Outcome outcome;

    /**
     * Shuffles the deck and deals it as evenly as possible. The first player in the list goes first.
     *
     * @param allowLow false if the highest value always wins
     */
    public Game(Deck deck, List<String> players, int roundLimit, boolean allowLow, RandomGenerator random) {
        this(deck, deal(deck, players, random), roundLimit, allowLow);
    }

    /** Starts from hands that have already been dealt. The first card in each list is the top one. */
    Game(Deck deck, Map<String, List<Card>> dealt, int roundLimit, boolean allowLow) {
        if (dealt.size() < MIN_PLAYERS || dealt.size() > MAX_PLAYERS) {
            throw new IllegalArgumentException("A game needs " + MIN_PLAYERS + " to " + MAX_PLAYERS + " players");
        }
        if (roundLimit < 1 || roundLimit > MAX_ROUNDS) {
            throw new IllegalArgumentException("The round limit must be 1 to " + MAX_ROUNDS);
        }
        dealt.forEach((player, cards) -> {
            if (cards.isEmpty()) {
                throw new IllegalArgumentException("There are not enough cards for every player");
            }
            hands.put(player, new ArrayDeque<>(cards));
        });
        this.deck = deck;
        this.roundLimit = roundLimit;
        this.allowLow = allowLow;
        this.seats = List.copyOf(hands.keySet());
        this.currentPlayer = seats.get(0);
    }

    private static Map<String, List<Card>> deal(Deck deck, List<String> players, RandomGenerator random) {
        Map<String, List<Card>> dealt = new LinkedHashMap<>();
        for (String player : players) {
            if (dealt.put(player, new ArrayList<>()) != null) {
                throw new IllegalArgumentException("Player " + player + " is listed twice");
            }
        }
        List<Card> cards = new ArrayList<>(deck.cards());
        Collections.shuffle(cards, java.util.Random.from(random));
        for (int i = 0; i < cards.size() && !players.isEmpty(); i++) {
            dealt.get(players.get(i % players.size())).add(cards.get(i));
        }
        return dealt;
    }

    /** Plays a round with the current player's selection. */
    public RoundResult play(String player, Selection selection) {
        if (isOver()) {
            throw new IllegalStateException("The game is over");
        }
        if (!player.equals(currentPlayer)) {
            throw new IllegalStateException("It is not this player's turn");
        }
        if (!isValid(selection)) {
            throw new IllegalArgumentException("Not a valid selection");
        }

        Map<String, Card> played = new LinkedHashMap<>();
        hands.forEach((p, hand) -> played.put(p, hand.removeFirst()));
        roundsPlayed++;

        Optional<String> winner = findWinner(played, selection);
        if (winner.isPresent()) {
            Deque<Card> hand = hands.get(winner.get());
            played.forEach((p, card) -> {
                if (!p.equals(winner.get())) {
                    hand.addLast(card);
                }
            });
            hand.addAll(pile);
            pile.clear();
            hand.addLast(played.get(winner.get()));
        } else {
            pile.addAll(played.values());
        }

        List<String> eliminated = hands.keySet().stream().filter(p -> hands.get(p).isEmpty()).toList();
        eliminated.forEach(hands::remove);

        //After a tie the same player goes again, if they still have cards
        if (winner.isPresent() || !hands.containsKey(currentPlayer)) {
            passTurn();
        }
        checkIfOver();
        return new RoundResult(roundsPlayed, selection, Collections.unmodifiableMap(played), winner, eliminated);
    }

    public boolean isValid(Selection selection) {
        return deck.hasAttribute(selection.attributeId())
                && (selection.direction() == Direction.HIGH || (selection.direction() == Direction.LOW && allowLow));
    }

    private static Optional<String> findWinner(Map<String, Card> played, Selection selection) {
        Collection<Card> cards = played.values();
        var stats = cards.stream().mapToInt(c -> c.stat(selection.attributeId()));
        int best = (selection.direction() == Direction.HIGH ? stats.max() : stats.min()).orElseThrow();

        List<String> winners = played.keySet().stream()
                .filter(p -> played.get(p).stat(selection.attributeId()) == best)
                .toList();
        return winners.size() == 1 ? Optional.of(winners.get(0)) : Optional.empty();
    }

    /** Takes a player out of the game. Their cards are removed from play. */
    public void removePlayer(String player) {
        if (isOver() || hands.remove(player) == null) {
            return;
        }
        if (player.equals(currentPlayer)) {
            passTurn();
        }
        checkIfOver();
    }

    /** Used when a player runs out of time. */
    public Selection randomSelection(RandomGenerator random) {
        String attribute = deck.attributes().get(random.nextInt(deck.attributes().size())).id();
        return new Selection(attribute, allowLow && random.nextBoolean() ? Direction.LOW : Direction.HIGH);
    }

    private void passTurn() {
        int seat = seats.indexOf(currentPlayer);
        for (int i = 1; i <= seats.size(); i++) {
            String next = seats.get((seat + i) % seats.size());
            if (hands.containsKey(next)) {
                currentPlayer = next;
                return;
            }
        }
    }

    private void checkIfOver() {
        if (hands.isEmpty()) {
            outcome = new Outcome(Outcome.Reason.NOBODY_LEFT, Optional.empty());
        } else if (hands.size() == 1) {
            outcome = new Outcome(Outcome.Reason.LAST_PLAYER_LEFT, Optional.of(activePlayers().get(0)));
        } else if (roundsPlayed == roundLimit) {
            outcome = new Outcome(Outcome.Reason.ROUND_LIMIT, playerWithMostCards());
        }
    }

    private Optional<String> playerWithMostCards() {
        int most = hands.values().stream().mapToInt(Deque::size).max().orElseThrow();
        List<String> leaders = hands.keySet().stream().filter(p -> cardCount(p) == most).toList();
        return leaders.size() == 1 ? Optional.of(leaders.get(0)) : Optional.empty();
    }

    public boolean isOver() {
        return outcome != null;
    }

    /** Empty until the game is over. */
    public Optional<Outcome> outcome() {
        return Optional.ofNullable(outcome);
    }

    /** Whose turn it is. Empty once the game is over. */
    public Optional<String> currentPlayer() {
        return isOver() ? Optional.empty() : Optional.of(currentPlayer);
    }

    /** Players who still have cards and have not left, in seat order. */
    public List<String> activePlayers() {
        return List.copyOf(hands.keySet());
    }

    /** Empty if the player is out of the game. */
    public Optional<Card> topCard(String player) {
        return Optional.ofNullable(hands.get(player)).map(Deque::peekFirst);
    }

    public int cardCount(String player) {
        Deque<Card> hand = hands.get(player);
        return hand == null ? 0 : hand.size();
    }

    public int pileSize() {
        return pile.size();
    }

    public Deck deck() {
        return deck;
    }

    public int roundLimit() {
        return roundLimit;
    }

    public int roundsPlayed() {
        return roundsPlayed;
    }
}
