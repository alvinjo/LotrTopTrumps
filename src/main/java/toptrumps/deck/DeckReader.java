package toptrumps.deck;

import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads deck files. Uploaded files can contain anything, so every value is checked, and all the
 * problems are reported together rather than one at a time.
 */
public final class DeckReader {

    public static final int MAX_BYTES = 256 * 1024;

    private static final int MIN_ATTRIBUTES = 2;
    private static final int MAX_ATTRIBUTES = 8;
    private static final int MIN_CARDS = 12; //two each for six players
    private static final int MAX_CARDS = 100;
    private static final int MAX_STAT = 999_999_999;
    private static final int MAX_NAME = 40;
    private static final int MAX_PROBLEMS = 10;

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,20}");
    //Control characters, line breaks and characters that reverse the direction of nearby text
    private static final Pattern HIDDEN = Pattern.compile("[\\p{Cc}\\u2028\\u2029\\u202A-\\u202E\\u2066-\\u2069]");

    private static final JsonMapper JSON = JsonMapper.builder(
            JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build()).build();

    private final List<String> problems = new ArrayList<>();

    /** The spreadsheet row of each card, or null for a JSON deck. */
    private final List<Integer> rows;

    private DeckReader(List<Integer> rows) {
        this.rows = rows;
    }

    /** Loads a built-in deck, e.g. "lotr" for src/main/resources/decks/lotr.json. */
    public static Deck builtIn(String id) {
        try (InputStream file = DeckReader.class.getResourceAsStream("/decks/" + id + ".json")) {
            if (file == null) {
                throw new IllegalArgumentException("There is no built-in deck called " + id);
            }
            return read(file.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Reads a CSV deck if that's what the file name says, which also names the deck. Otherwise reads JSON. */
    public static Deck read(byte[] file, String fileName) {
        checkSize(file);
        if (file.length > 1 && file[0] == 'P' && file[1] == 'K') { //how every .xlsx file starts
            throw new InvalidDeckException(List.of("This is a spreadsheet file. Save it as CSV and upload that instead"));
        }
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            return read(file);
        }
        CsvDeck csv = CsvDeck.parse(file, deckName(fileName.substring(0, fileName.length() - 4)));
        return new DeckReader(csv.rows()).readDeck(csv.root());
    }

    private static String deckName(String fileName) {
        String name = HIDDEN.matcher(fileName).replaceAll("").strip();
        if (name.length() > MAX_NAME) {
            name = name.substring(0, Character.isHighSurrogate(name.charAt(MAX_NAME - 1)) ? MAX_NAME - 1 : MAX_NAME);
        }
        return name.isBlank() ? "My deck" : name;
    }

    private static void checkSize(byte[] file) {
        if (file.length > MAX_BYTES) {
            throw new InvalidDeckException(List.of("The file is bigger than " + MAX_BYTES / 1024 + " KB"));
        }
    }

    public static Deck read(byte[] file) {
        checkSize(file);
        JsonNode root;
        try {
            root = JSON.readTree(file);
        } catch (JacksonException e) {
            String line = e.getLocation() == null || e.getLocation().getLineNr() < 1 ? ""
                    : " Look around line " + e.getLocation().getLineNr() + ".";
            throw new InvalidDeckException(List.of("The file isn't valid JSON." + line));
        }
        if (root == null || !root.isObject()) {
            throw new InvalidDeckException(List.of("The file must have a name, attributes and cards"));
        }
        return new DeckReader(null).readDeck(root);
    }

    private Deck readDeck(JsonNode root) {
        String name = text(root, "name", "The deck", MAX_NAME, true);
        List<Attribute> attributes = readAttributes(root.path("attributes"));
        List<Card> cards = readCards(root.path("cards"), attributes);
        if (!problems.isEmpty()) {
            List<String> shown = new ArrayList<>(problems.subList(0, Math.min(problems.size(), MAX_PROBLEMS)));
            if (problems.size() > MAX_PROBLEMS) {
                shown.add("And " + (problems.size() - MAX_PROBLEMS) + " more");
            }
            throw new InvalidDeckException(shown);
        }
        return new Deck(name, attributes, cards);
    }

    private List<Attribute> readAttributes(JsonNode nodes) {
        List<Attribute> attributes = new ArrayList<>();
        if (!isList(nodes, "attributes", MIN_ATTRIBUTES, MAX_ATTRIBUTES)) {
            return attributes;
        }
        Set<String> ids = new HashSet<>();
        Set<String> labels = new HashSet<>();
        for (int i = 0; i < nodes.size(); i++) {
            JsonNode node = nodes.get(i);
            String where = "Attribute " + (i + 1);
            String id = text(node, "id", where, 20, true);
            String label = text(node, "label", where, 20, true);
            String unit = text(node, "unit", where, 10, false);
            if (id != null && !ID.matcher(id).matches()) {
                problems.add(where + ": the id can only have letters, numbers, - and _");
            } else if (id != null && !ids.add(id)) {
                problems.add(where + ": the id \"" + id + "\" is already used");
            }
            if (label != null && !labels.add(label.toLowerCase(Locale.ROOT))) {
                problems.add(where + ": the label \"" + label + "\" is already used");
            }
            attributes.add(new Attribute(id, label, unit));
        }
        return attributes;
    }

    private List<Card> readCards(JsonNode nodes, List<Attribute> attributes) {
        List<Card> cards = new ArrayList<>();
        if (!isList(nodes, "cards", MIN_CARDS, MAX_CARDS)) {
            return cards;
        }
        Set<String> names = new HashSet<>();
        for (int i = 0; i < nodes.size(); i++) {
            JsonNode node = nodes.get(i);
            String where = rows == null ? "Card " + (i + 1) : "Row " + rows.get(i);
            String name = text(node, "name", where, MAX_NAME, true);
            if (name != null) {
                where += " (" + name + ")";
                if (!names.add(name.toLowerCase(Locale.ROOT))) {
                    problems.add(where + ": another card has the same name");
                }
            }
            String group = text(node, "group", where, 30, false);
            Map<String, Integer> stats = readStats(node.path("stats"), attributes, where);
            if (name != null) {
                cards.add(new Card(name, group, stats));
            }
        }
        return cards;
    }

    private Map<String, Integer> readStats(JsonNode node, List<Attribute> attributes, String where) {
        Map<String, Integer> stats = new LinkedHashMap<>();
        if (!node.isObject()) {
            problems.add(where + ": the stats are missing");
            return stats;
        }
        if (attributes.isEmpty()) {
            return stats; //already reported
        }
        Set<String> ids = new HashSet<>();
        for (Attribute attribute : attributes) {
            String id = attribute.id();
            if (id == null || !ids.add(id)) {
                continue; //already reported
            }
            JsonNode value = node.path(id);
            String name = rows == null || attribute.label() == null ? id : attribute.label();
            if (value.isMissingNode() || value.isNull()) {
                problems.add(where + ": no value for " + name);
            } else if (!value.isIntegralNumber() || !value.canConvertToInt()
                    || value.intValue() < 0 || value.intValue() > MAX_STAT) {
                problems.add(where + ": " + name + " must be a whole number from 0 to "
                        + String.format(Locale.UK, "%,d", MAX_STAT));
            } else {
                stats.put(id, value.intValue());
            }
        }
        for (String id : node.propertyNames()) {
            if (!ids.contains(id)) {
                problems.add(where + ": \"" + shorten(id) + "\" isn't one of the attributes");
            }
        }
        return stats;
    }

    private boolean isList(JsonNode node, String name, int min, int max) {
        if (!node.isArray()) {
            problems.add("The deck needs a list of " + name);
            return false;
        }
        if (node.size() < min || node.size() > max) {
            problems.add("The deck needs " + min + " to " + max + " " + name + ", but has " + node.size());
            return false;
        }
        return true;
    }

    /** Returns null if the text is missing or can't be used. */
    private String text(JsonNode parent, String field, String where, int maxLength, boolean required) {
        JsonNode node = parent.path(field);
        if (node.isMissingNode() || node.isNull() || (node.isString() && node.stringValue().isBlank())) {
            if (required) {
                problems.add(where + ": the " + field + " is missing");
            }
            return null;
        }
        if (!node.isString()) {
            problems.add(where + ": the " + field + " must be text in quotes");
            return null;
        }
        String text = node.stringValue().strip();
        if (text.length() > maxLength) {
            problems.add(where + ": the " + field + " is longer than " + maxLength + " characters");
            return null;
        }
        if (HIDDEN.matcher(text).find()) {
            problems.add(where + ": the " + field + " has characters that can't be shown");
            return null;
        }
        return text;
    }

    private static String shorten(String text) {
        String visible = HIDDEN.matcher(text).replaceAll("");
        return visible.length() <= 20 ? visible : visible.substring(0, 20) + "...";
    }
}
