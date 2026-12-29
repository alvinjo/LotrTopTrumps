package toptrumps.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import toptrumps.deck.Attribute;
import toptrumps.lobby.DeckCatalog;
import toptrumps.lobby.LobbyException;
import toptrumps.lobby.LobbyService;
import toptrumps.lobby.LobbySettings;
import toptrumps.lobby.LobbySummary;
import toptrumps.lobby.Seat;

import java.util.List;

/** Finding, creating and joining lobbies. Everything after that goes over the WebSocket. */
@RestController
@RequestMapping("/api")
class LobbyController {

    record CreateRequest(String name, LobbySettings settings) {
    }

    record JoinRequest(String name) {
    }

    record DeckSummary(String id, String name, List<Attribute> attributes, int cards) {
    }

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
    Seat create(@RequestBody CreateRequest request) {
        return lobbies.create(request.name(), request.settings());
    }

    @PostMapping("/lobbies/{code}/players")
    @ResponseStatus(HttpStatus.CREATED)
    Seat join(@PathVariable String code, @RequestBody JoinRequest request) {
        return lobbies.get(code).join(request.name());
    }

    @ExceptionHandler
    ResponseEntity<ErrorMessage> refused(LobbyException e) {
        HttpStatus status = switch (e.code()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case NOT_HOST, NOT_YOUR_TURN -> HttpStatus.FORBIDDEN;
            case FULL, NAME_TAKEN, IN_PROGRESS -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.status(status).body(ErrorMessage.of(e));
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorMessage unreadable(HttpMessageNotReadableException e) {
        return ErrorMessage.unreadable();
    }
}
