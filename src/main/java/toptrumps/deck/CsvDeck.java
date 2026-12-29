package toptrumps.deck;

import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a spreadsheet saved as CSV into the same shape as a JSON deck, so both get the same checks.
 * The first column is the card's name, a column called Group is optional, and every other column is
 * an attribute with its unit in brackets, e.g. "Top speed (mph)".
 *
 * @param rows the spreadsheet row each card came from
 */
record CsvDeck(ObjectNode root, List<Integer> rows) {

    //1.000 is left out because it means a thousand in some countries
    private static final Pattern WHOLE_NUMBER = Pattern.compile("(\\d{1,15}|\\d{1,3}(?:,\\d{3}){1,4})(?:\\.0{1,2})?");
    private static final Pattern FEET_AND_INCHES = Pattern.compile("(\\d{1,7})['\u2019] ?(\\d|1[01])[\"\u201D]?");
    private static final String INCHES = "inches";

    static CsvDeck parse(byte[] file, String deckName) {
        List<List<String>> table = split(decode(file));
        int header = 0;
        while (header < table.size() && isBlank(table.get(header))) {
            header++;
        }
        if (header == table.size()) {
            throw new InvalidDeckException(List.of("The file is empty"));
        }

        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.put("name", deckName);
        List<String> headings = table.get(header);
        int columns = headings.size();
        while (columns > 1 && headings.get(columns - 1).isBlank()) {
            columns--;
        }
        int groupColumn = -1;
        boolean[] inches = new boolean[columns];
        ArrayNode attributes = root.putArray("attributes");
        for (int c = 1; c < columns; c++) {
            String heading = headings.get(c).strip();
            if (groupColumn < 0 && heading.equalsIgnoreCase("group")) {
                groupColumn = c;
                continue;
            }
            ObjectNode attribute = attributes.addObject().put("id", id(c));
            int bracket = heading.endsWith(")") ? heading.lastIndexOf('(') : -1;
            if (bracket >= 0) {
                String unit = heading.substring(bracket + 1, heading.length() - 1).strip();
                inches[c] = unit.equalsIgnoreCase(INCHES);
                attribute.put("unit", inches[c] ? INCHES : unit);
                heading = heading.substring(0, bracket).strip();
            }
            attribute.put("label", heading);
        }

        ArrayNode cards = root.putArray("cards");
        List<Integer> rows = new ArrayList<>();
        for (int r = header + 1; r < table.size(); r++) {
            List<String> cells = table.get(r);
            if (isBlank(cells)) {
                continue;
            }
            for (int c = columns; c < cells.size(); c++) {
                if (!cells.get(c).isBlank()) {
                    throw new InvalidDeckException(List.of("Row " + (r + 1) + " has more columns than the headings"));
                }
            }
            rows.add(r + 1);
            ObjectNode card = cards.addObject().put("name", cells.get(0));
            ObjectNode stats = card.putObject("stats");
            for (int c = 1; c < Math.min(columns, cells.size()); c++) {
                String cell = cells.get(c).strip();
                if (c == groupColumn) {
                    card.put("group", cell);
                } else if (!cell.isEmpty()) {
                    putStat(stats, id(c), cell, inches[c]);
                }
            }
        }
        return new CsvDeck(root, rows);
    }

    private static String id(int column) {
        return "c" + column;
    }

    /** Anything that isn't a whole number is kept as text, which is reported when the deck is checked. */
    private static void putStat(ObjectNode stats, String id, String cell, boolean inches) {
        Matcher number = WHOLE_NUMBER.matcher(cell);
        Matcher height = FEET_AND_INCHES.matcher(cell);
        if (number.matches()) {
            stats.put(id, Long.parseLong(number.group(1).replace(",", "")));
        } else if (inches && height.matches()) {
            stats.put(id, Long.parseLong(height.group(1)) * 12 + Long.parseLong(height.group(2)));
        } else {
            stats.put(id, cell);
        }
    }

    private static boolean isBlank(List<String> cells) {
        return cells.stream().allMatch(String::isBlank);
    }

    /** Excel saves CSV files as either UTF-8 or the older Windows encoding, without saying which. */
    private static String decode(byte[] file) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString();
        } catch (CharacterCodingException e) {
            text = new String(file, Charset.forName("windows-1252"));
        }
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private static List<List<String>> split(String text) {
        char separator = separator(text);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        int quotedRow = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch != '"') {
                    cell.append(ch);
                } else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else {
                    quoted = false;
                }
            } else if (ch == '"' && cell.isEmpty()) {
                quoted = true;
                quotedRow = rows.size() + 1;
            } else if (ch == separator) {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(cell.toString());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(ch);
            }
        }
        if (quoted) {
            throw new InvalidDeckException(List.of("Row " + quotedRow + " has a quote mark that is never closed"));
        }
        row.add(cell.toString());
        rows.add(row);
        return rows;
    }

    /** Excel uses semicolons in countries where a comma is the decimal point. */
    private static char separator(String text) {
        int commas = 0;
        int semicolons = 0;
        int tabs = 0;
        boolean quoted = false;
        for (char ch : text.stripLeading().toCharArray()) {
            if (ch == '"') {
                quoted = !quoted;
            } else if (!quoted) {
                if (ch == '\n' || ch == '\r') {
                    break;
                }
                commas += ch == ',' ? 1 : 0;
                semicolons += ch == ';' ? 1 : 0;
                tabs += ch == '\t' ? 1 : 0;
            }
        }
        return semicolons > commas && semicolons >= tabs ? ';' : tabs > commas ? '\t' : ',';
    }
}
