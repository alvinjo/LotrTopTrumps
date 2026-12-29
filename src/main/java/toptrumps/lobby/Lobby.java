package toptrumps.lobby;

import toptrumps.deck.Deck;
import toptrumps.game.Game;
import toptrumps.game.RoundResult;
import toptrumps.game.Selection;
import toptrumps.lobby.LobbyException.Code;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * A group of players and the game they are playing. Player actions, timers and disconnects can all
 * arrive on different threads, so every way in is synchronized and they are handled one at a time.
 */
public class Lobby {

    public enum Phase {
        WAITING, PLAYING, FINISHED
    }

    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N} _-]{0,14}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String code;
    private final DeckCatalog decks;
    private final LobbyTimings timings;
    private final Timers timers;
    private final Consumer<Lobby> onClosed;

    private final List<Member> members = new ArrayList<>(); //longest-waiting first
    private int membersSoFar = 0;
    private final Set<String> removedAddresses = new HashSet<>(); //who the host doesn't want back
    private String hostId;
    private LobbySettings settings;
    private Deck deck;
    private Deck uploadedDeck; //null until the host uploads one
    private int deckVersion = 0;
    private Phase phase = Phase.WAITING;
    private boolean closed = false;

    private Game game;
    private Map<String, String> names = Map.of(); //of everyone who started the game
    private LobbyView.RoundView lastRound;
    private boolean picking; //false while a round's cards are being shown
    private final Set<String> readyIds = new HashSet<>(); //who has pressed continue
    private long gameTimerEnds;

    private final LobbyTimer gameTimer = new LobbyTimer(); //the turn, or the wait after a round
    private final LobbyTimer idleTimer = new LobbyTimer();

    public Lobby(String code, LobbySettings settings, DeckCatalog decks, LobbyTimings timings, Timers timers,
                 Consumer<Lobby> onClosed) {
        settings.validate();
        this.code = code;
        this.settings = settings;
        this.deck = decks.get(settings.deckId());
        this.decks = decks;
        this.timings = timings;
        this.timers = timers;
        this.onClosed = onClosed;
    }

    public String code() {
        return code;
    }

    /**
     * Takes a seat. The player then has the usual reconnect time to open their connection.
     *
     * @param address where the player is connecting from, so they can be kept out if they are removed
     */
    public synchronized Seat join(String requestedName, String address) {
        checkOpen();
        if (removedAddresses.contains(address)) {
            throw new LobbyException(Code.REMOVED, "The host removed you from this lobby");
        }
        String name = requestedName == null ? "" : requestedName.strip();
        if (!NAME.matcher(name).matches()) {
            throw new LobbyException(Code.INVALID, "Names are 1 to 15 letters, numbers, spaces, - or _");
        }
        if (NameFilter.isOffensive(name)) {
            throw new LobbyException(Code.INVALID, "Choose a different name");
        }
        if (phase == Phase.PLAYING) {
            throw new LobbyException(Code.IN_PROGRESS, "The game has already started");
        }
        if (members.size() >= settings.players()) {
            throw new LobbyException(Code.FULL, "The lobby is full");
        }
        if (members.stream().anyMatch(m -> m.name.equalsIgnoreCase(name))) {
            throw new LobbyException(Code.NAME_TAKEN, "Someone in the lobby is already using that name");
        }
        Member member = new Member("p" + ++membersSoFar, newToken(), name, address);
        members.add(member);
        if (hostId == null) {
            hostId = member.id;
        }
        waitForConnection(member);
        restartIdleTimer();
        broadcast();
        return new Seat(code, member.id, member.token);
    }

    /** Opens or replaces a player's connection. */
    public synchronized void connect(String token, Connection connection) {
        Member member = member(token);
        if (member.connection != null) {
            member.connection.close("Opened in another tab");
        }
        member.connection = connection;
        member.reconnectTimer.cancel();
        broadcast();
    }

    /** Ignored if the player has already connected again or left. */
    public synchronized void disconnected(String token, Connection connection) {
        find(token).filter(m -> m.connection == connection).ifPresent(member -> {
            member.connection = null;
            waitForConnection(member);
            broadcast();
        });
    }

    public synchronized void leave(String token) {
        remove(member(token), "You left the lobby");
    }

    /** Removes another player, even during a game, and stops them from joining again. */
    public synchronized void kick(String token, String playerId) {
        Member host = checkHost(token);
        Member member = members.stream().filter(m -> m.id.equals(playerId)).findFirst().orElse(null);
        if (member == null) {
            return; //they have just left
        }
        if (member == host) {
            throw new LobbyException(Code.INVALID, "You can't remove yourself");
        }
        if (!member.address.equals(host.address)) { //otherwise it would keep out everyone in the host's home
            removedAddresses.add(member.address);
        }
        remove(member, "The host removed you from the lobby");
    }

    synchronized boolean isPlaying() {
        return phase == Phase.PLAYING;
    }

    /** @param change makes the new settings from the current ones, so quick changes can't undo each other */
    public synchronized void changeSettings(String token, UnaryOperator<LobbySettings> change) {
        checkHostBetweenGames(token);
        LobbySettings newSettings = change.apply(settings);
        if (newSettings == null) {
            throw new LobbyException(Code.INVALID, "The settings are missing");
        }
        newSettings.validate();
        if (newSettings.players() < members.size()) {
            throw new LobbyException(Code.INVALID, "There are already " + members.size() + " players in the lobby");
        }
        useDeck(deckFor(newSettings));
        settings = newSettings;
        restartIdleTimer();
        broadcast();
    }

    /** Lets a deck be refused before the work of reading it. */
    public synchronized void checkCanUpload(String token) {
        checkHostBetweenGames(token);
        if (settings.visibility() != Visibility.PRIVATE) {
            throw new LobbyException(Code.INVALID, "Uploaded decks can only be used in private lobbies");
        }
    }

    /** Replaces any earlier upload and switches to it. */
    public synchronized void uploadDeck(String token, Deck newDeck) {
        checkCanUpload(token);
        uploadedDeck = newDeck;
        useDeck(newDeck);
        settings = settings.withUploadedDeck();
        restartIdleTimer();
        broadcast();
    }

    /** Every card in the chosen deck, for anyone in the lobby to look through. */
    public synchronized Deck deck(String token) {
        member(token);
        return deck;
    }

    private Deck deckFor(LobbySettings newSettings) {
        if (!LobbySettings.UPLOADED_DECK.equals(newSettings.deckId())) {
            return decks.get(newSettings.deckId());
        }
        if (uploadedDeck == null) {
            throw new LobbyException(Code.INVALID, "Upload a deck first");
        }
        return uploadedDeck;
    }

    private void useDeck(Deck newDeck) {
        if (newDeck != deck) {
            deck = newDeck;
            deckVersion++;
        }
    }

    /** Starts the first game or a rematch. The lobby doesn't have to be full. */
    public synchronized void start(String token) {
        checkHostBetweenGames(token);
        if (members.size() < Game.MIN_PLAYERS) {
            throw new LobbyException(Code.INVALID, "You need at least " + Game.MIN_PLAYERS + " players");
        }
        game = new Game(deck, members.stream().map(m -> m.id).toList(), settings.maxRounds(),
                settings.allowLow(), RANDOM);
        names = new LinkedHashMap<>();
        members.forEach(m -> names.put(m.id, m.name));
        lastRound = null;
        phase = Phase.PLAYING;
        idleTimer.cancel();
        startTurn();
    }

    public synchronized void pick(String token, Selection selection) {
        Member member = member(token);
        if (phase != Phase.PLAYING || !picking || !game.currentPlayer().equals(Optional.of(member.id))) {
            throw new LobbyException(Code.NOT_YOUR_TURN, "It isn't your turn to pick");
        }
        if (!game.isValid(selection)) {
            throw new LobbyException(Code.INVALID, "That isn't a valid pick");
        }
        playRound(selection, false);
    }

    /** The player has finished looking at the round's cards. Ignored if the game has already moved on. */
    public synchronized void continueGame(String token) {
        Member member = member(token);
        if (!isRevealing() || !readyIds.add(member.id)) {
            return; //pressing it again must not send everyone another update
        }
        if (waitingFor().isEmpty()) {
            endReveal();
        } else {
            broadcast();
        }
    }

    /** Empty unless the lobby is public and someone could join it right now. */
    public synchronized Optional<LobbySummary> summary() {
        if (closed || members.isEmpty() || settings.visibility() != Visibility.PUBLIC
                || phase == Phase.PLAYING || members.size() >= settings.players()) {
            return Optional.empty();
        }
        String host = members.stream().filter(m -> m.id.equals(hostId)).findFirst().orElseThrow().name;
        return Optional.of(new LobbySummary(code, host, members.size(), settings.players(), deck.name(),
                settings.roundLimit()));
    }

    public synchronized void close(String reason) {
        if (closed) {
            return;
        }
        closed = true;
        gameTimer.cancel();
        idleTimer.cancel();
        for (Member member : members) {
            member.reconnectTimer.cancel();
            if (member.connection != null) {
                member.connection.close(reason);
            }
        }
        members.clear();
        onClosed.accept(this);
    }

    private void startTurn() {
        picking = true;
        startGameTimer(timings.turn(), () -> playRound(game.randomSelection(RANDOM), true));
        broadcast();
    }

    private void playRound(Selection selection, boolean timedOut) {
        String player = game.currentPlayer().orElseThrow();
        RoundResult result = game.play(player, selection);
        lastRound = new LobbyView.RoundView(result.round(), selection, timedOut, player,
                result.cards().entrySet().stream()
                        .map(e -> new LobbyView.PlayedCard(e.getKey(), names.get(e.getKey()), e.getValue()))
                        .toList(),
                result.winner().orElse(null), result.eliminated());
        picking = false;
        readyIds.clear();
        startGameTimer(timings.reveal(), this::endReveal);
        broadcast();
    }

    private boolean isRevealing() {
        return phase == Phase.PLAYING && !picking;
    }

    /** Everyone who played the round, including anyone it knocked out, unless they have left. */
    private List<String> waitingFor() {
        return members.stream()
                .map(m -> m.id)
                .filter(id -> !readyIds.contains(id) && lastRound.cards().stream().anyMatch(c -> c.playerId().equals(id)))
                .toList();
    }

    private void endReveal() {
        if (game.isOver()) {
            finish();
            broadcast();
        } else {
            startTurn();
        }
    }

    private void startGameTimer(Duration delay, Runnable task) {
        gameTimerEnds = timers.nowMillis() + delay.toMillis();
        gameTimer.start(delay, task);
    }

    private void finish() {
        gameTimer.cancel();
        picking = false;
        phase = Phase.FINISHED;
        restartIdleTimer();
    }

    private void remove(Member member, String reason) {
        members.remove(member);
        member.reconnectTimer.cancel();
        if (member.connection != null) {
            member.connection.close(reason);
        }
        if (members.isEmpty()) {
            close("Everyone left");
            return;
        }
        if (member.id.equals(hostId)) {
            hostId = members.stream().filter(m -> m.connection != null).findFirst().orElse(members.get(0)).id;
        }
        if (phase == Phase.PLAYING) {
            boolean wasTheirTurn = picking && game.currentPlayer().equals(Optional.of(member.id));
            boolean wasOver = game.isOver(); //the last round's cards are still being shown
            game.removePlayer(member.id);
            if (game.isOver() && !wasOver) {
                finish();
            } else if (wasTheirTurn) {
                startTurn();
                return;
            } else if (isRevealing() && waitingFor().isEmpty()) {
                endReveal();
                return;
            }
        }
        broadcast();
    }

    private void waitForConnection(Member member) {
        member.reconnectTimer.start(timings.reconnect(), () -> remove(member, "Disconnected"));
    }

    private void restartIdleTimer() {
        idleTimer.start(timings.idle(), () -> close("The lobby was closed because nothing was happening"));
    }

    private void checkOpen() {
        if (closed) {
            throw new LobbyException(Code.NOT_FOUND, "That lobby no longer exists");
        }
    }

    private Member checkHost(String token) {
        Member member = member(token);
        if (!member.id.equals(hostId)) {
            throw new LobbyException(Code.NOT_HOST, "Only the host can do that");
        }
        return member;
    }

    private void checkHostBetweenGames(String token) {
        checkHost(token);
        if (phase == Phase.PLAYING) {
            throw new LobbyException(Code.IN_PROGRESS, "The game has already started");
        }
    }

    private Optional<Member> find(String token) {
        return members.stream().filter(m -> m.token.equals(token)).findFirst();
    }

    private Member member(String token) {
        checkOpen();
        return find(token).orElseThrow(() -> new LobbyException(Code.NOT_FOUND, "You are no longer in this lobby"));
    }

    private static String newToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private void broadcast() {
        for (Member member : members) {
            if (member.connection != null) {
                member.connection.send(viewFor(member));
            }
        }
    }

    private LobbyView viewFor(Member viewer) {
        List<LobbyView.PlayerView> players = members.stream()
                .map(m -> new LobbyView.PlayerView(m.id, m.name, m.connection != null,
                        game != null && game.activePlayers().contains(m.id),
                        game == null ? 0 : game.cardCount(m.id)))
                .toList();
        return new LobbyView("state", code, phase, viewer.id, hostId, settings,
                new LobbyView.DeckView(deckVersion, deck.name(), deck.attributes(), deck.cards().size()),
                uploadedDeck == null ? null : uploadedDeck.name(), players, game == null ? null : gameFor(viewer));
    }

    private LobbyView.GameView gameFor(Member viewer) {
        boolean playing = phase == Phase.PLAYING;
        LobbyView.OutcomeView outcome = playing ? null : game.outcome()
                .map(o -> new LobbyView.OutcomeView(o.reason(), o.winner().orElse(null), standings()))
                .orElse(null);
        return new LobbyView.GameView(game.deck().attributes(), game.roundsPlayed(), game.roundLimit(),
                picking ? game.currentPlayer().orElse(null) : null,
                isRevealing() ? waitingFor() : List.of(),
                playing ? Math.max(0, gameTimerEnds - timers.nowMillis()) : null,
                game.topCard(viewer.id).orElse(null), game.pileSize(), lastRound, outcome);
    }

    private List<LobbyView.Standing> standings() {
        return names.entrySet().stream()
                .map(e -> new LobbyView.Standing(e.getKey(), e.getValue(), game.cardCount(e.getKey())))
                .sorted(Comparator.comparingInt(LobbyView.Standing::cards).reversed())
                .toList();
    }

    private class Member {
        private final String id;
        private final String token;
        private final String name;
        private final String address;
        private final LobbyTimer reconnectTimer = new LobbyTimer();
        private Connection connection; //null while disconnected

        private Member(String id, String token, String name, String address) {
            this.id = id;
            this.token = token;
            this.name = name;
            this.address = address;
        }
    }

    /**
     * Runs one task at a time while holding the lobby's lock. A task that was already waiting for the
     * lock when its timer was cancelled or restarted does nothing.
     */
    private class LobbyTimer {
        private Timers.Timer timer;
        private int version = 0;

        private void start(Duration delay, Runnable task) {
            cancel();
            int startedVersion = version;
            timer = timers.schedule(delay, () -> {
                synchronized (Lobby.this) {
                    if (version == startedVersion && !closed) {
                        task.run();
                    }
                }
            });
        }

        private void cancel() {
            version++;
            if (timer != null) {
                timer.cancel();
                timer = null;
            }
        }
    }
}
