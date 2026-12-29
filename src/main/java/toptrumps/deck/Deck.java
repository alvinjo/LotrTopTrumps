package toptrumps.deck;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** A card category: the attributes to compare, and cards that each have a value for all of them. */
public record Deck(String name, List<Attribute> attributes, List<Card> cards) {

    public Deck {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("The deck needs a name");
        }
        if (attributes == null || attributes.isEmpty()) {
            throw new IllegalArgumentException("The deck needs at least one attribute");
        }
        if (cards == null || cards.isEmpty()) {
            throw new IllegalArgumentException("The deck needs at least one card");
        }
        if (attributes.stream().anyMatch(Objects::isNull) || cards.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("The deck has an empty entry in its attributes or cards");
        }
        attributes = List.copyOf(attributes);
        cards = List.copyOf(cards);

        Set<String> ids = new HashSet<>();
        for (Attribute attribute : attributes) {
            if (attribute.id() == null || attribute.id().isBlank()
                    || attribute.label() == null || attribute.label().isBlank()) {
                throw new IllegalArgumentException("Every attribute needs an id and a label");
            }
            if (!ids.add(attribute.id())) {
                throw new IllegalArgumentException("Attribute " + attribute.id() + " is listed twice");
            }
        }
        Set<String> names = new HashSet<>();
        for (Card card : cards) {
            if (!names.add(card.name())) {
                throw new IllegalArgumentException("Card " + card.name() + " is listed twice");
            }
            if (!card.stats().keySet().equals(ids)) {
                throw new IllegalArgumentException(card.name() + " must have a value for each of " + ids);
            }
        }
    }

    public boolean hasAttribute(String attributeId) {
        return attributes.stream().anyMatch(a -> a.id().equals(attributeId));
    }
}
