package toptrumps.deck;

/** Something cards can be compared on. The unit is optional and may be null. */
public record Attribute(String id, String label, String unit) {
}
