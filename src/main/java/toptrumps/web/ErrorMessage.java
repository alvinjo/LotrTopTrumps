package toptrumps.web;

import toptrumps.lobby.LobbyException;

record ErrorMessage(String type, LobbyException.Code code, String message) {

    static ErrorMessage of(LobbyException e) {
        return new ErrorMessage("error", e.code(), e.getMessage());
    }

    static ErrorMessage unreadable() {
        return new ErrorMessage("error", LobbyException.Code.INVALID, "That request could not be read");
    }
}
