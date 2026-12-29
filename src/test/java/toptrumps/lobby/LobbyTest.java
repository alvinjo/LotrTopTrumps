package toptrumps.lobby;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import toptrumps.deck.Attribute;
import toptrumps.deck.Card;
import toptrumps.deck.Deck;
import toptrumps.game.Direction;
import toptrumps.game.Outcome;
import toptrumps.game.Selection;
import toptrumps.lobby.Lobby.Phase;
import toptrumps.lobby.LobbyException.Code;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class LobbyTest {

    private static final Selection PICK = new Selection("age", Direction.HIGH);
    private static final Duration REVEAL = Duration.ofSeconds(30);

    private final FakeTimers timers = new FakeTimers();
    private final LobbyService service = new LobbyService(new DeckCatalog(),
            new LobbyTimings(Duration.ofSeconds(20), Duration.ofSeconds(35), REVEAL, Duration.ofMinutes(15)), timers,
            new Limits(200, 0, 0, 0, 0, 0, 0, 0));
    private Lobby lobby;

    private static LobbySettings settings(int players, Visibility visibility) {
        return new LobbySettings(players, "lotr", 20, visibility, true);
    }

    /** A player with a browser that remembers what it was last sent. */
    private class Player implements Connection {
        final Seat seat;
        LobbyView view;
        String closedBecause;

        Player(Seat seat) {
            this.seat = seat;
            lobby.connect(seat.token(), this);
        }

        @Override
        public void send(Object message) {
            view = (LobbyView) message;
        }

        @Override
        public void close(String reason) {
            closedBecause = reason;
        }

        boolean myTurn() {
            return seat.playerId().equals(view.game().currentPlayerId());
        }

        void pick() {
            lobby.pick(seat.token(), PICK);
        }

        void ready() {
            lobby.continueGame(seat.token());
        }

        void disconnect() {
            lobby.disconnected(seat.token(), this);
        }

        List<String> names() {
            return view.players().stream().map(LobbyView.PlayerView::name).toList();
        }
    }

    private Player create(int players) {
        Seat seat = service.create("Host", settings(players, Visibility.PUBLIC), "host");
        lobby = service.get(seat.code());
        return new Player(seat);
    }

    private Player join(String name) {
        return new Player(lobby.join(name, "somewhere"));
    }

    private static void assertRefused(Code code, Executable action) {
        assertEquals(code, assertThrows(LobbyException.class, action).code());
    }

    private static void seconds(FakeTimers timers, int seconds) {
        timers.advance(Duration.ofSeconds(seconds));
    }

    // Joining

    @Test
    void playersSeeEachOtherJoin() {
        Player host = create(3);
        Player guest = join("Guest");
        assertEquals(List.of("Host", "Guest"), host.names());
        assertEquals(host.seat.playerId(), guest.view.hostId());
        assertEquals(guest.seat.playerId(), guest.view.you());
        assertEquals(Phase.WAITING, guest.view.phase());
    }

    @Test
    void joiningIsRefusedWhenItShouldBe() {
        Player host = create(2);
        assertRefused(Code.NAME_TAKEN, () -> lobby.join(" host ", "somewhere"));
        assertRefused(Code.INVALID, () -> lobby.join(null, "somewhere"));
        assertRefused(Code.INVALID, () -> lobby.join("  ", "somewhere"));
        assertRefused(Code.INVALID, () -> lobby.join("<b>hi</b>", "somewhere"));
        assertRefused(Code.INVALID, () -> lobby.join("sixteenletters16", "somewhere"));
        join("Guest");
        assertRefused(Code.FULL, () -> lobby.join("Third", "somewhere"));
        lobby.start(host.seat.token());
        assertRefused(Code.IN_PROGRESS, () -> lobby.join("Third", "somewhere"));
        assertRefused(Code.NOT_FOUND, () -> service.get("NOPE22"));
    }

    @Test
    void codesIgnoreCase() {
        Player host = create(2);
        assertSame(lobby, service.get(" " + host.seat.code().toLowerCase() + " "));
    }

    @Test
    void failedCreateLeavesNothingBehind() {
        assertRefused(Code.INVALID, () -> service.create("", settings(2, Visibility.PUBLIC), "host"));
        assertRefused(Code.INVALID, () -> service.create("Host", settings(7, Visibility.PUBLIC), "host"));
        assertRefused(Code.INVALID, () -> service.create("Host", null, "host"));
        assertRefused(Code.INVALID, () -> service.create("Host", new LobbySettings(2, "nope", 20, Visibility.PUBLIC, true), "host"));
        assertRefused(Code.INVALID, () -> service.create("Host", new LobbySettings(2, "lotr", 15, Visibility.PUBLIC, true), "host"));
        assertRefused(Code.INVALID, () -> service.create("Host", new LobbySettings(2, "lotr", 20, null, true), "host"));
        assertEquals(0, service.count());
        assertEquals(0, timers.waiting());
    }

    @Test
    void onlyJoinablePublicLobbiesAreListed() {
        Player host = create(2);
        assertEquals(List.of(new LobbySummary(host.seat.code(), "Host", 1, 2, "Lord of the Rings", 20)), service.joinable());
        lobby.changeSettings(host.seat.token(), current -> settings(2, Visibility.PRIVATE));
        assertEquals(List.of(), service.joinable());
        lobby.changeSettings(host.seat.token(), current -> settings(3, Visibility.PUBLIC));
        join("Guest");
        assertEquals(1, service.joinable().size());
        lobby.start(host.seat.token());
        assertEquals(List.of(), service.joinable());
    }

    // Host

    @Test
    void onlyTheHostCanChangeSettingsAndStart() {
        create(3);
        Player guest = join("Guest");
        assertRefused(Code.NOT_HOST, () -> lobby.start(guest.seat.token()));
        assertRefused(Code.NOT_HOST, () -> lobby.changeSettings(guest.seat.token(), current -> settings(2, Visibility.PUBLIC)));
    }

    @Test
    void settingsAreCheckedAndLockDuringAGame() {
        Player host = create(3);
        assertRefused(Code.INVALID, () -> lobby.start(host.seat.token()));
        join("B");
        join("C");
        assertRefused(Code.INVALID, () -> lobby.changeSettings(host.seat.token(), current -> settings(2, Visibility.PUBLIC)));
        assertRefused(Code.INVALID, () -> lobby.changeSettings(host.seat.token(), current -> null));
        lobby.changeSettings(host.seat.token(), current -> new LobbySettings(4, "lotr", null, Visibility.PRIVATE, true));
        assertEquals(4, host.view.settings().players());
        lobby.start(host.seat.token());
        assertEquals(200, host.view.game().maxRounds());
        assertRefused(Code.IN_PROGRESS, () -> lobby.changeSettings(host.seat.token(), current -> settings(4, Visibility.PUBLIC)));
        assertRefused(Code.IN_PROGRESS, () -> lobby.start(host.seat.token()));
    }

    @Test
    void longestWaitingPlayerBecomesHost() {
        Player host = create(3);
        Player second = join("Second");
        Player third = join("Third");
        lobby.leave(host.seat.token());
        assertNotNull(host.closedBecause);
        assertEquals(second.seat.playerId(), third.view.hostId());
        assertEquals(List.of("Second", "Third"), third.names());
        assertRefused(Code.NOT_FOUND, () -> lobby.leave(host.seat.token()));
    }

    @Test
    void removedPlayersCannotComeBack() {
        Player host = create(3);
        Player guest = join("Guest");
        assertRefused(Code.NOT_HOST, () -> lobby.kick(guest.seat.token(), host.seat.playerId()));
        assertRefused(Code.INVALID, () -> lobby.kick(host.seat.token(), host.seat.playerId()));
        lobby.kick(host.seat.token(), "nobody");
        lobby.kick(host.seat.token(), guest.seat.playerId());
        assertEquals("The host removed you from the lobby", guest.closedBecause);
        assertEquals(List.of("Host"), host.names());
        assertRefused(Code.NOT_FOUND, () -> lobby.connect(guest.seat.token(), guest));
        assertRefused(Code.REMOVED, () -> lobby.join("Another name", "somewhere"));
        lobby.join("Friend", "elsewhere");
    }

    @Test
    void removingSomeoneFromTheHostsHomeDoesNotBlockIt() {
        Player host = create(3);
        Seat sibling = lobby.join("Sibling", "host");
        lobby.kick(host.seat.token(), sibling.playerId());
        lobby.join("Parent", "host");
    }

    @Test
    void removingAPlayerDuringTheirTurnMovesTheGameOn() {
        Player host = create(3);
        Player second = join("Second");
        join("Third");
        lobby.start(host.seat.token());
        Player picker = host.myTurn() ? host : second;
        if (picker == host) { //the first player starts, so make it someone else's turn
            lobby.kick(host.seat.token(), second.seat.playerId());
            assertEquals(Phase.PLAYING, host.view.phase());
            assertEquals(2, host.view.players().size());
        }
        String other = host.view.players().get(1).id();
        lobby.kick(host.seat.token(), other);
        assertEquals(Phase.FINISHED, host.view.phase());
    }

    @Test
    void thereIsALimitOnLobbies() {
        for (int i = 0; i < 200; i++) {
            create(2);
        }
        assertRefused(Code.TOO_MANY, () -> service.create("Host", settings(2, Visibility.PUBLIC), "host"));
        lobby.close("Finished");
        create(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"fuck", "xXfuckerXx", "F u c k", "f_u_c_k", "fuuuuck", "sh1t", "Shit99", "FÜCK", "big shit"})
    void offensiveNamesAreRefused(String name) {
        create(2);
        assertRefused(Code.INVALID, () -> lobby.join(name, "somewhere"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Yoshito", "Nazir", "Scunthorpe", "Cooney", "Nigeria", "Mish Itoh", "Dick", "J R R", "Zoë 7", "Atwater", "Bob 1000"})
    void ordinaryNamesAreAllowed(String name) {
        create(2);
        lobby.join(name, "somewhere");
    }

    // Uploaded decks

    private static Deck smallDeck(String name) {
        List<Card> cards = IntStream.range(0, 12).mapToObj(i -> new Card(name + i, null, Map.of("power", i))).toList();
        return new Deck(name, List.of(new Attribute("power", "Power", null)), cards);
    }

    @Test
    void uploadedDeckIsUsedAndCanBeSwappedBack() {
        Player host = create(2);
        Player guest = join("Guest");
        lobby.changeSettings(host.seat.token(), current -> settings(2, Visibility.PRIVATE));
        lobby.uploadDeck(host.seat.token(), smallDeck("Mine"));
        assertEquals("Mine", guest.view.deck().name());
        assertEquals("uploaded", guest.view.settings().deckId());
        assertEquals(12, lobby.deck(guest.seat.token()).cards().size());
        int version = guest.view.deck().version();
        lobby.uploadDeck(host.seat.token(), smallDeck("Mine"));
        assertNotEquals(version, guest.view.deck().version());

        lobby.start(host.seat.token());
        lobby.pick(host.seat.token(), new Selection("power", Direction.HIGH));
        assertRefused(Code.IN_PROGRESS, () -> lobby.uploadDeck(host.seat.token(), smallDeck("Late")));
        timers.advance(Duration.ofSeconds(50 * 20));
        assertEquals(Phase.FINISHED, host.view.phase());

        lobby.changeSettings(host.seat.token(), current -> settings(2, Visibility.PRIVATE));
        assertEquals("Lord of the Rings", guest.view.deck().name());
        assertEquals("Mine", guest.view.uploadedDeck());
        assertEquals("power", guest.view.game().attributes().get(0).id()); //the results still make sense
    }

    @Test
    void uploadsAreOnlyForTheHostOfAPrivateLobby() {
        Player host = create(2);
        Player guest = join("Guest");
        LobbySettings uploaded = new LobbySettings(2, "uploaded", 20, Visibility.PRIVATE, true);
        assertRefused(Code.INVALID, () -> lobby.uploadDeck(host.seat.token(), smallDeck("Mine")));
        assertRefused(Code.INVALID, () -> lobby.changeSettings(host.seat.token(), current -> uploaded));
        lobby.changeSettings(host.seat.token(), current -> settings(2, Visibility.PRIVATE));
        assertRefused(Code.NOT_HOST, () -> lobby.uploadDeck(guest.seat.token(), smallDeck("Mine")));
        assertRefused(Code.NOT_FOUND, () -> lobby.deck("guess"));
        lobby.uploadDeck(host.seat.token(), smallDeck("Mine"));
        assertRefused(Code.INVALID, () -> lobby.changeSettings(host.seat.token(),current -> 
                new LobbySettings(2, "uploaded", 20, Visibility.PUBLIC, true)));
        assertEquals(Visibility.PRIVATE, host.view.settings().visibility());
        assertRefused(Code.INVALID, () -> service.create("Host", uploaded, "host"));
    }

    // Playing

    @Test
    void playersOnlySeeTheirOwnCardUntilTheReveal() {
        Player host = create(2);
        Player guest = join("Guest");
        lobby.start(host.seat.token());
        assertNotNull(host.view.game().yourCard());
        assertNotEquals(host.view.game().yourCard(), guest.view.game().yourCard());
        String hostCard = host.view.game().yourCard().name();
        assertFalse(guest.view.toString().contains(hostCard));

        host.pick();
        assertTrue(guest.view.game().lastRound().cards().stream().anyMatch(c -> c.card().name().equals(hostCard)));
    }

    @Test
    void picksAreOnlyAllowedOnYourTurnAndNotDuringTheReveal() {
        Player host = create(2);
        Player guest = join("Guest");
        assertRefused(Code.NOT_YOUR_TURN, host::pick);
        lobby.start(host.seat.token());
        assertRefused(Code.NOT_YOUR_TURN, guest::pick);
        assertRefused(Code.INVALID, () -> lobby.pick(host.seat.token(), new Selection("speed", Direction.HIGH)));
        assertRefused(Code.INVALID, () -> lobby.pick(host.seat.token(), new Selection("age", null)));
        host.pick();
        assertNull(guest.view.game().currentPlayerId());
        assertRefused(Code.NOT_YOUR_TURN, host::pick);
        assertRefused(Code.NOT_YOUR_TURN, guest::pick);
        timers.advance(REVEAL);
        assertNotNull(guest.view.game().currentPlayerId());
        assertEquals(1, guest.view.game().roundsPlayed());
    }

    @Test
    void randomPickIsMadeAfterExactlyTwentySeconds() {
        Player host = create(2);
        join("Guest");
        lobby.start(host.seat.token());
        assertEquals(20_000, host.view.game().millisLeft());
        timers.advance(Duration.ofMillis(19_999));
        assertEquals(0, host.view.game().roundsPlayed());
        timers.advance(Duration.ofMillis(1));
        assertEquals(1, host.view.game().roundsPlayed());
        assertTrue(host.view.game().lastRound().timedOut());
        assertEquals(host.seat.playerId(), host.view.game().lastRound().pickedById());
    }

    @Test
    void timerThatWasAlreadyRunningWhenThePlayerPickedDoesNothing() {
        Player host = create(2);
        join("Guest");
        lobby.start(host.seat.token());
        List<Runnable> lateTimers = timers.pending();
        host.pick();
        lateTimers.forEach(Runnable::run);
        assertEquals(1, host.view.game().roundsPlayed());
        assertFalse(host.view.game().lastRound().timedOut());
    }

    @Test
    void gameLeftAloneFinishesAndCanBeReplayed() {
        Player host = create(2);
        Player guest = join("Guest");
        lobby.start(host.seat.token());
        timers.advance(Duration.ofSeconds(50 * 20));
        assertEquals(Phase.FINISHED, guest.view.phase());
        assertNotNull(guest.view.game().outcome());
        assertNull(guest.view.game().currentPlayerId());
        assertNotNull(guest.view.game().lastRound());

        lobby.start(host.seat.token());
        assertEquals(Phase.PLAYING, guest.view.phase());
        assertEquals(0, guest.view.game().roundsPlayed());
        assertNull(guest.view.game().lastRound());
        assertNull(guest.view.game().outcome());
    }

    @Test
    void twoPicksAtOnceOnlyPlayOneRound() throws Exception {
        for (int i = 0; i < 200; i++) {
            Player host = create(2);
            join("Guest");
            lobby.start(host.seat.token());
            CountDownLatch go = new CountDownLatch(1);
            AtomicInteger refused = new AtomicInteger();
            Runnable pick = () -> {
                try {
                    go.await();
                    host.pick();
                } catch (LobbyException e) {
                    refused.incrementAndGet();
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            };
            Thread one = Thread.ofPlatform().start(pick);
            Thread two = Thread.ofPlatform().start(pick);
            go.countDown();
            one.join();
            two.join();
            assertEquals(1, refused.get());
            assertEquals(1, host.view.game().roundsPlayed());
        }
    }

    // Continuing after a round

    @Test
    void gameWaitsForEveryoneToContinue() {
        Player host = create(3);
        Player second = join("Second");
        Player third = join("Third");
        lobby.start(host.seat.token());
        host.pick();
        host.ready();
        LobbyView before = third.view;
        host.ready();
        assertSame(before, third.view); //pressing it again sends nothing
        third.ready();
        assertEquals(List.of(second.seat.playerId()), host.view.game().waitingForIds());
        assertNull(host.view.game().currentPlayerId());
        second.ready();
        assertNotNull(host.view.game().currentPlayerId());
        assertEquals(20_000, host.view.game().millisLeft());
        second.ready(); //too late to matter
        assertEquals(20_000, host.view.game().millisLeft());
    }

    @Test
    void gameContinuesByItselfAfterThirtySeconds() {
        Player host = create(2);
        join("Guest");
        lobby.start(host.seat.token());
        host.pick();
        host.ready();
        seconds(timers, 29);
        assertNull(host.view.game().currentPlayerId());
        seconds(timers, 1);
        assertNotNull(host.view.game().currentPlayerId());
    }

    @Test
    void refreshDoesNotSkipTheCards() {
        Player host = create(2);
        Player guest = join("Guest");
        lobby.start(host.seat.token());
        host.pick();
        host.ready();
        guest.disconnect();
        assertEquals(List.of(guest.seat.playerId()), host.view.game().waitingForIds());
        Player back = new Player(guest.seat);
        assertEquals(List.of(guest.seat.playerId()), back.view.game().waitingForIds());
        back.ready();
        assertNotNull(host.view.game().currentPlayerId());
    }

    @Test
    void leavingStopsThePlayerBeingWaitedFor() {
        Player host = create(3);
        Player second = join("Second");
        Player third = join("Third");
        lobby.start(host.seat.token());
        host.pick();
        host.ready();
        second.ready();
        lobby.leave(third.seat.token());
        assertNotNull(host.view.game().currentPlayerId());
    }

    @Test
    void lastRoundIsShownBeforeTheResults() {
        Player host = create(2);
        Player guest = join("Guest");
        lobby.changeSettings(host.seat.token(), current -> new LobbySettings(2, "lotr", 10, Visibility.PUBLIC, true));
        lobby.start(host.seat.token());
        while (host.view.game().roundsPlayed() < 10 && host.view.phase() == Phase.PLAYING) {
            (host.myTurn() ? host : guest).pick();
            if (host.view.game().roundsPlayed() < 10) {
                host.ready();
                guest.ready();
            }
        }
        assertEquals(Phase.PLAYING, host.view.phase());
        assertNull(host.view.game().outcome());
        host.ready();
        guest.ready();
        assertEquals(Phase.FINISHED, guest.view.phase());
        assertNotNull(guest.view.game().outcome());
    }

    @Test
    void lowPicksAreRefusedWhenTurnedOff() {
        Player host = create(2);
        join("Guest");
        lobby.changeSettings(host.seat.token(), current -> new LobbySettings(2, "lotr", 20, Visibility.PUBLIC, false));
        lobby.start(host.seat.token());
        assertRefused(Code.INVALID, () -> lobby.pick(host.seat.token(), new Selection("age", Direction.LOW)));
        host.pick();
        assertEquals(1, host.view.game().roundsPlayed());
    }

    // Disconnecting and leaving

    @Test
    void playerCanReconnectWithinThirtyFiveSeconds() {
        Player host = create(3);
        Player guest = join("Guest");
        join("Third");
        lobby.start(host.seat.token());
        guest.disconnect();
        assertFalse(host.view.players().get(1).connected());
        seconds(timers, 34);
        assertEquals(3, host.view.players().size());

        Player back = new Player(guest.seat);
        assertEquals(guest.seat.playerId(), back.view.you());
        assertNotNull(back.view.game().yourCard());
        seconds(timers, 60);
        assertEquals(3, host.view.players().size());
    }

    @Test
    void playerIsDroppedAfterThirtyFiveSecondsAndTheirCardsLeavePlay() {
        Player host = create(3);
        Player guest = join("Guest");
        join("Third");
        lobby.start(host.seat.token());
        guest.disconnect();
        seconds(timers, 36);
        assertEquals(List.of("Host", "Third"), host.names());
        assertEquals(Phase.PLAYING, host.view.phase());
        int inPlay = host.view.players().stream().mapToInt(LobbyView.PlayerView::cards).sum() + host.view.game().pile();
        assertTrue(inPlay < 31, "still in play: " + inPlay);
        assertRefused(Code.NOT_FOUND, () -> new Player(guest.seat));
    }

    @Test
    void someoneWhoNeverConnectsIsDropped() {
        Player host = create(3);
        lobby.join("Ghost", "somewhere");
        assertEquals(2, host.view.players().size());
        seconds(timers, 36);
        assertEquals(List.of("Host"), host.names());
    }

    @Test
    void secondTabReplacesTheFirst() {
        Player host = create(2);
        Player newTab = new Player(host.seat);
        assertNotNull(host.closedBecause);
        host.disconnect(); //the old tab closing must not disconnect the new one
        seconds(timers, 60);
        assertTrue(newTab.view.players().get(0).connected());
        assertEquals(1, service.count());
    }

    @Test
    void leavingOnYourTurnPassesItOnWithANewTimer() {
        Player host = create(3);
        Player second = join("Second");
        join("Third");
        lobby.start(host.seat.token());
        seconds(timers, 15);
        lobby.leave(host.seat.token());
        assertTrue(second.myTurn());
        assertEquals(0, second.view.game().roundsPlayed());
        seconds(timers, 19);
        assertEquals(0, second.view.game().roundsPlayed());
        seconds(timers, 1);
        assertEquals(1, second.view.game().roundsPlayed());
    }

    @Test
    void leavingOnSomeoneElsesTurnDoesNotRestartTheirTimer() {
        Player host = create(3);
        Player second = join("Second");
        join("Third");
        lobby.start(host.seat.token());
        seconds(timers, 15);
        lobby.leave(second.seat.token());
        assertTrue(host.myTurn());
        assertEquals(5_000, host.view.game().millisLeft());
    }

    @Test
    void lastPlayerLeftWinsAndCanWaitForSomeoneNew() {
        Player host = create(2);
        Player guest = join("Guest");
        lobby.start(host.seat.token());
        lobby.leave(guest.seat.token());
        assertEquals(Phase.FINISHED, host.view.phase());
        LobbyView.OutcomeView outcome = host.view.game().outcome();
        assertEquals(Outcome.Reason.LAST_PLAYER_LEFT, outcome.reason());
        assertEquals(host.seat.playerId(), outcome.winnerId());
        assertEquals(List.of("Host", "Guest"), outcome.standings().stream().map(LobbyView.Standing::name).toList());
        assertEquals(0, outcome.standings().get(1).cards());
        join("New");
        lobby.start(host.seat.token());
        assertEquals(Phase.PLAYING, host.view.phase());
    }

    // Closing

    @Test
    void lobbyClosesWhenEveryoneHasGone() {
        Player host = create(2);
        Player guest = join("Guest");
        lobby.start(host.seat.token());
        lobby.leave(host.seat.token());
        guest.disconnect();
        seconds(timers, 36);
        assertEquals(0, service.count());
        assertEquals(0, timers.waiting());
        assertRefused(Code.NOT_FOUND, () -> lobby.join("Late", "somewhere"));
    }

    @Test
    void unusedLobbyClosesButNotDuringAGame() {
        Player host = create(2);
        timers.advance(Duration.ofMinutes(14));
        lobby.changeSettings(host.seat.token(), current -> new LobbySettings(2, "lotr", null, Visibility.PUBLIC, true));
        timers.advance(Duration.ofMinutes(14));
        Player guest = join("Guest");
        lobby.start(host.seat.token());
        timers.advance(Duration.ofMinutes(5));
        assertEquals(1, service.count());
        timers.advance(Duration.ofMinutes(200 * 50 / 60 + 17));
        assertEquals(0, service.count());
        assertNotNull(guest.closedBecause);
        assertEquals(0, timers.waiting());
    }
}
