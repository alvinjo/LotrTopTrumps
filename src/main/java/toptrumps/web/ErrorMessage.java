package toptrumps.web;

import toptrumps.deck.InvalidDeckException;
import toptrumps.lobby.LobbyException;

import java.util.List;

/** @param problems only for a deck that was refused, otherwise empty */
record ErrorMessage(String type, LobbyException.Code code, String message, List<String> problems) {

    static ErrorMessage of(LobbyException e) {
        return new ErrorMessage("error", e.code(), e.getMessage(), List.of());
    }

    static ErrorMessage unreadable() {
        return new ErrorMessage("error", LobbyException.Code.INVALID, "That request could not be read",
                List.of());
    }

    static ErrorMessage of(InvalidDeckException e) {
        return new ErrorMessage("error", LobbyException.Code.INVALID, e.getMessage(), e.problems());
    }
}
