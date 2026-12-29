package toptrumps.lobby;

/** Given to a player when they join. The token is secret and lets them connect and reconnect. */
public record Seat(String code, String playerId, String token) {
}
