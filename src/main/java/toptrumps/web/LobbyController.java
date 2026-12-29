package toptrumps.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import toptrumps.deck.Attribute;
import toptrumps.deck.Deck;
import toptrumps.deck.DeckReader;
import toptrumps.deck.InvalidDeckException;
import toptrumps.lobby.DeckCatalog;
import toptrumps.lobby.Lobby;
import toptrumps.lobby.LobbyException;
import toptrumps.lobby.LobbyService;
import toptrumps.lobby.LobbySettings;
import toptrumps.lobby.LobbySummary;
import toptrumps.lobby.Seat;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Finding, creating and joining lobbies, and their decks. Everything else goes over the WebSocket. */
@RestController
@RequestMapping("/api")
class LobbyController {

    record CreateRequest(String name, LobbySettings settings) {
    }

    record JoinRequest(String name) {
    }

    record DeckSummary(String id, String name, List<Attribute> attributes, int cards) {
    }

    private static final String TOKEN = "X-Player-Token";

    private final LobbyService lobbies;
    private final DeckCatalog decks;

    LobbyController(LobbyService lobbies, DeckCatalog decks) {
        this.lobbies = lobbies;
        this.decks = decks;
    }

    @GetMapping("/decks")
    List<DeckSummary> decks() {
        return decks.all().entrySet().stream()
                .map(e -> new DeckSummary(e.getKey(), e.getValue().name(), e.getValue().attributes(),
                        e.getValue().cards().size()))
                .toList();
    }

    @GetMapping("/lobbies")
    List<LobbySummary> lobbies() {
        return lobbies.joinable();
    }

    @PostMapping("/lobbies")
    @ResponseStatus(HttpStatus.CREATED)
    Seat create(@RequestBody CreateRequest request, HttpServletRequest http) {
        return lobbies.create(request.name(), request.settings(), ClientAddress.of(http));
    }

    @PostMapping("/lobbies/{code}/players")
    @ResponseStatus(HttpStatus.CREATED)
    Seat join(@PathVariable String code, @RequestBody JoinRequest request, HttpServletRequest http) {
        return lobbies.get(code).join(request.name(), ClientAddress.of(http));
    }

    @GetMapping("/lobbies/{code}/deck")
    Deck deck(@PathVariable String code, @RequestHeader(TOKEN) String token) {
        return lobbies.get(code).deck(token);
    }

    /**
     * The body is the deck file itself. It is read by hand so that huge files can be cut short.
     *
     * @param file the file's name, which says whether it is CSV or JSON
     */
    @PostMapping("/lobbies/{code}/deck")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void uploadDeck(@PathVariable String code, @RequestHeader(TOKEN) String token,
                    @RequestParam(defaultValue = "") String file, InputStream body)
            throws IOException {
        Lobby lobby = lobbies.get(code);
        lobby.checkCanUpload(token);
        lobby.uploadDeck(token, DeckReader.read(body.readNBytes(DeckReader.MAX_BYTES + 1), file));
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorMessage badDeck(InvalidDeckException e) {
        return ErrorMessage.of(e);
    }

    @ExceptionHandler
    ResponseEntity<ErrorMessage> refused(LobbyException e) {
        HttpStatus status = switch (e.code()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case NOT_HOST, NOT_YOUR_TURN, REMOVED -> HttpStatus.FORBIDDEN;
            case FULL, NAME_TAKEN, IN_PROGRESS -> HttpStatus.CONFLICT;
            case TOO_MANY -> HttpStatus.TOO_MANY_REQUESTS;
        };
        return ResponseEntity.status(status).body(ErrorMessage.of(e));
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorMessage unreadable(HttpMessageNotReadableException e) {
        return ErrorMessage.unreadable();
    }
}
