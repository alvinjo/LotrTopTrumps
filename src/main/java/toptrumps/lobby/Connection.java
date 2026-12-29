package toptrumps.lobby;

/** A player's open browser connection. Neither method may block, as lobbies call them while locked. */
public interface Connection {

    void send(Object message);

    /** Sends anything already queued, then closes. */
    void close(String reason);
}
