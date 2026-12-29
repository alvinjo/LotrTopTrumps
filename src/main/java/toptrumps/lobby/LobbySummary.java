package toptrumps.lobby;

/** A lobby as shown in the public list. */
public record LobbySummary(String code, String host, int players, int maxPlayers, String deck, Integer roundLimit) {
}
