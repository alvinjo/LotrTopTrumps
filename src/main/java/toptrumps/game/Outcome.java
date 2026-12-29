package toptrumps.game;

import java.util.Optional;

/** How a finished game ended. The winner is empty for a draw. */
public record Outcome(Reason reason, Optional<String> winner) {

    public enum Reason {
        LAST_PLAYER_LEFT, NOBODY_LEFT, ROUND_LIMIT
    }
}
