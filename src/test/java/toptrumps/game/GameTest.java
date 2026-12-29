package toptrumps.game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import toptrumps.deck.Attribute;
import toptrumps.deck.Card;
import toptrumps.deck.Deck;
import toptrumps.deck.DeckReader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class GameTest {

    private static final Selection HIGH = new Selection("power", Direction.HIGH);
    private static final Selection LOW = new Selection("power", Direction.LOW);

    private int cardNumber = 0;

    /** Hands are lists of power values, top card first. Players are called a, b, c... */
    private Game game(int roundLimit, int[]... hands) {
        return game(roundLimit, true, hands);
    }

    private Game game(int roundLimit, boolean allowLow, int[]... hands) {
        Map<String, List<Card>> dealt = new LinkedHashMap<>();
        List<Card> all = new ArrayList<>();
        for (int[] hand : hands) {
            List<Card> cards = new ArrayList<>();
            for (int power : hand) {
                cards.add(new Card("card" + cardNumber++, null, Map.of("power", power)));
            }
            dealt.put(String.valueOf((char) ('a' + dealt.size())), cards);
            all.addAll(cards);
        }
        return new Game(new Deck("Test", List.of(new Attribute("power", "Power", null)), all), dealt, roundLimit, allowLow);
    }

    private static int[] hand(int... powers) {
        return powers;
    }

    private static int top(Game game, String player) {
        return game.topCard(player).orElseThrow().stat("power");
    }

    @Test
    void highestWinsOnHigh() {
        Game game = game(20, hand(1, 1), hand(5, 1), hand(3, 1));
        RoundResult result = game.play("a", HIGH);
        assertEquals(Optional.of("b"), result.winner());
        assertEquals(List.of(1, 4, 1), List.of(game.cardCount("a"), game.cardCount("b"), game.cardCount("c")));
    }

    @Test
    void lowestWinsOnLow() {
        assertEquals(Optional.of("a"), game(20, hand(1, 1), hand(5, 1)).play("a", LOW).winner());
    }

    @Test
    void lowCanBeTurnedOff() {
        Game game = game(20, false, hand(1, 1), hand(5, 1));
        assertThrows(IllegalArgumentException.class, () -> game.play("a", LOW));
        assertEquals(0, game.roundsPlayed());
        for (int seed = 0; seed < 100; seed++) {
            assertEquals(Direction.HIGH, game.randomSelection(new Random(seed)).direction());
        }
        assertEquals(Optional.of("b"), game.play("a", HIGH).winner());
    }

    @Test
    void winnersOwnCardGoesToTheBack() {
        Game game = game(20, hand(9), hand(2, 1, 1, 1));
        game.play("a", HIGH);
        assertEquals(2, top(game, "a"));
        game.play("b", HIGH);
        assertEquals(9, top(game, "a"));
    }

    @Test
    void turnPassesInOrderWhoeverWon() {
        Game game = game(20, hand(9, 9, 9, 9), hand(1, 1, 1, 1), hand(1, 1, 1, 1));
        game.play("a", HIGH);
        assertEquals(Optional.of("b"), game.currentPlayer());
        game.play("b", HIGH);
        assertEquals(Optional.of("c"), game.currentPlayer());
        game.play("c", HIGH);
        assertEquals(Optional.of("a"), game.currentPlayer());
    }

    @Test
    void tieGoesToThePileAndTheSamePlayerPicksAgain() {
        Game game = game(20, hand(5, 9), hand(5, 1, 1), hand(2, 1, 1));
        RoundResult tie = game.play("a", HIGH);
        assertEquals(Optional.empty(), tie.winner());
        assertEquals(3, game.pileSize());
        assertEquals(Optional.of("a"), game.currentPlayer());

        game.play("a", HIGH);
        assertEquals(0, game.pileSize());
        assertEquals(6, game.cardCount("a")); //own card, 2 won and 3 from the pile
    }

    @Test
    void tieBelowTheBestCardDoesNotMatter() {
        assertEquals(Optional.of("a"), game(20, hand(5, 1), hand(2, 1), hand(2, 1)).play("a", HIGH).winner());
    }

    @Test
    void turnMovesOnIfThePlayerTiesTheirLastCard() {
        Game game = game(20, hand(5), hand(5, 1), hand(2, 1));
        RoundResult result = game.play("a", HIGH);
        assertEquals(List.of("a"), result.eliminated());
        assertEquals(Optional.of("b"), game.currentPlayer());
    }

    @Test
    void playersWithNoCardsAreOutAndSkipped() {
        Game game = game(20, hand(9, 9), hand(1), hand(1, 1));
        assertEquals(List.of("b"), game.play("a", HIGH).eliminated());
        assertEquals(List.of("a", "c"), game.activePlayers());
        assertEquals(Optional.of("c"), game.currentPlayer());
        assertTrue(game.topCard("b").isEmpty());
    }

    @Test
    void lastPlayerLeftWins() {
        Game game = game(20, hand(9), hand(1));
        game.play("a", HIGH);
        assertEquals(new Outcome(Outcome.Reason.LAST_PLAYER_LEFT, Optional.of("a")), game.outcome().orElseThrow());
        assertTrue(game.currentPlayer().isEmpty());
        assertThrows(IllegalStateException.class, () -> game.play("a", HIGH));
    }

    @Test
    void drawIfTheLastCardsTie() {
        Game game = game(20, hand(5), hand(5));
        game.play("a", HIGH);
        assertEquals(new Outcome(Outcome.Reason.NOBODY_LEFT, Optional.empty()), game.outcome().orElseThrow());
    }

    @Test
    void mostCardsWinsAtTheRoundLimit() {
        Game game = game(2, hand(9, 9, 9), hand(1, 1, 1));
        game.play("a", HIGH);
        assertFalse(game.isOver());
        game.play("b", HIGH);
        assertEquals(new Outcome(Outcome.Reason.ROUND_LIMIT, Optional.of("a")), game.outcome().orElseThrow());
    }

    @Test
    void equalMostCardsAtTheRoundLimitIsADraw() {
        Game game = game(2, hand(9, 1, 1), hand(1, 9, 1));
        game.play("a", HIGH);
        game.play("b", HIGH);
        assertEquals(new Outcome(Outcome.Reason.ROUND_LIMIT, Optional.empty()), game.outcome().orElseThrow());
    }

    @Test
    void removedPlayersCardsLeavePlay() {
        Game game = game(20, hand(1, 1), hand(1, 1), hand(1, 1));
        game.removePlayer("a");
        assertEquals(List.of("b", "c"), game.activePlayers());
        assertEquals(List.of(0, 2, 2), List.of(game.cardCount("a"), game.cardCount("b"), game.cardCount("c")));
        assertEquals(Optional.of("b"), game.currentPlayer());
        assertEquals(0, game.roundsPlayed());
    }

    @Test
    void removingAPlayerKeepsThePileAndTheTurn() {
        Game game = game(20, hand(5, 9), hand(5, 1), hand(5, 1));
        game.play("a", HIGH);
        game.removePlayer("b");
        assertEquals(3, game.pileSize());
        assertEquals(Optional.of("a"), game.currentPlayer());
    }

    @Test
    void lastPlayerWinsWhenTheOthersLeave() {
        Game game = game(20, hand(1), hand(1));
        game.removePlayer("a");
        assertEquals(new Outcome(Outcome.Reason.LAST_PLAYER_LEFT, Optional.of("b")), game.outcome().orElseThrow());
        game.removePlayer("b"); //leaving afterwards does not change the result
        assertEquals(Optional.of("b"), game.outcome().orElseThrow().winner());
    }

    @Test
    void badMovesAreRefusedAndChangeNothing() {
        Game game = game(20, hand(9, 9), hand(1, 1));
        assertThrows(IllegalStateException.class, () -> game.play("b", HIGH));
        assertThrows(IllegalArgumentException.class, () -> game.play("a", new Selection("speed", Direction.HIGH)));
        assertThrows(IllegalArgumentException.class, () -> game.play("a", new Selection("power", null)));
        assertEquals(2, game.cardCount("a"));
        assertEquals(0, game.roundsPlayed());
    }

    @Test
    void badSetupsAreRefused() {
        Deck deck = DeckReader.builtIn("lotr");
        Random random = new Random(1);
        assertThrows(IllegalArgumentException.class, () -> new Game(deck, List.of(), 20, true, random));
        assertThrows(IllegalArgumentException.class, () -> new Game(deck, List.of("a"), 20, true, random));
        assertThrows(IllegalArgumentException.class, () -> new Game(deck, List.of("a", "a"), 20, true, random));
        assertThrows(IllegalArgumentException.class,
                () -> new Game(deck, List.of("a", "b", "c", "d", "e", "f", "g"), 20, true, random));
        assertThrows(IllegalArgumentException.class, () -> new Game(deck, List.of("a", "b"), 0, true, random));
        assertThrows(IllegalArgumentException.class, () -> new Game(deck, List.of("a", "b"), 201, true, random));
        assertThrows(IllegalArgumentException.class, () -> game(20, hand(1), hand()));
    }

    /** Plays full random games, with players sometimes leaving, checking no cards go missing. */
    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4, 5, 6})
    void simulatedGamesFinishWithEveryCardAccountedFor(int players) {
        Deck deck = DeckReader.builtIn("lotr");
        List<String> ids = List.of("a", "b", "c", "d", "e", "f").subList(0, players);
        for (int seed = 0; seed < 1000; seed++) {
            Random random = new Random(seed);
            Game game = new Game(deck, ids, Game.MAX_ROUNDS, seed % 3 != 0, random);
            int smallest = ids.stream().mapToInt(game::cardCount).min().orElseThrow();
            int largest = ids.stream().mapToInt(game::cardCount).max().orElseThrow();
            assertTrue(largest - smallest <= 1);

            int removed = 0;
            while (!game.isOver()) {
                if (seed % 2 == 1 && random.nextInt(20) == 0) {
                    String leaver = game.activePlayers().get(random.nextInt(game.activePlayers().size()));
                    removed += game.cardCount(leaver);
                    game.removePlayer(leaver);
                } else {
                    game.play(game.currentPlayer().orElseThrow(), game.randomSelection(random));
                }
                int inPlay = ids.stream().mapToInt(game::cardCount).sum() + game.pileSize();
                assertEquals(deck.cards().size(), inPlay + removed, "seed " + seed);
                assertTrue(game.roundsPlayed() <= Game.MAX_ROUNDS);
            }
        }
    }
}
