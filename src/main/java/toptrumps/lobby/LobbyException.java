package toptrumps.lobby;

/** Something a player tried to do that isn't allowed. The message is shown to them. */
public class LobbyException extends RuntimeException {

    public enum Code {
        INVALID, NOT_FOUND, FULL, NAME_TAKEN, IN_PROGRESS, NOT_HOST, NOT_YOUR_TURN, REMOVED, TOO_MANY
    }

    private final Code code;

    public LobbyException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
