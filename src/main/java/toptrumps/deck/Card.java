package toptrumps.deck;

import java.util.Map;

/** Stats are keyed by attribute id. The group (e.g. "Hobbit") is optional and may be null. */
public record Card(String name, String group, Map<String, Integer> stats) {

    public Card {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Every card needs a name");
        }
        if (stats == null) {
            throw new IllegalArgumentException(name + " has no stats");
        }
        stats.forEach((id, value) -> {
            if (value == null) {
                throw new IllegalArgumentException(name + " has no value for " + id);
            }
        });
        stats = Map.copyOf(stats);
    }

    public int stat(String attributeId) {
        Integer value = stats.get(attributeId);
        if (value == null) {
            throw new IllegalArgumentException(name + " has no value for " + attributeId);
        }
        return value;
    }
}
