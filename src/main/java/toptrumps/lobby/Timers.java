package toptrumps.lobby;

import java.time.Duration;

/** The clock used by lobbies, so tests can control time. */
public interface Timers {

    long nowMillis();

    Timer schedule(Duration delay, Runnable task);

    interface Timer {
        void cancel();
    }
}
