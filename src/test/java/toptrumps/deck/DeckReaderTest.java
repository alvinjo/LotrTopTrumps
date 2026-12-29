package toptrumps.deck;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class DeckReaderTest {

    private static final String ATTRIBUTES = "{'id':'p','label':'Power'},{'id':'s','label':'Speed','unit':'mph'}";

    /** A valid deck with 12 cards, followed by any extra ones. Single quotes are used for readability. */
    private static String deck(String attributes, String... extraCards) {
        String cards = IntStream.rangeClosed(1, 12)
                .mapToObj(i -> "{'name':'Card" + i + "','stats':{'p':" + i + ",'s':5}}").collect(Collectors.joining(","));
        for (String card : extraCards) {
            cards += "," + card;
        }
        return "{'name':'Test','attributes':[" + attributes + "],'cards':[" + cards + "]}";
    }

    private static Deck read(String json) {
        return DeckReader.read(json.replace('\'', '"').getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> problems(String json) {
        return assertThrows(InvalidDeckException.class, () -> read(json)).problems();
    }

    private static int height(String name) {
        return DeckReader.builtIn("lotr").cards().stream()
                .filter(c -> c.name().equals(name)).findFirst().orElseThrow().stat("height");
    }

    @Test
    void readsTheLotrDeckWithHeightsInInches() {
        Deck deck = DeckReader.builtIn("lotr");
        assertEquals("Lord of the Rings", deck.name());
        assertEquals(6, deck.attributes().size());
        assertEquals(31, deck.cards().size());
        assertEquals(46, height("Frodo Baggins"));
        assertEquals(69, height("Gandalf The White"));
        assertEquals(70, height("Legolas"));
        assertThrows(IllegalArgumentException.class, () -> DeckReader.builtIn("nope"));
    }

    @Test
    void readsTheExampleDeck() throws Exception {
        assertEquals(12, DeckReader.read(Files.readAllBytes(Path.of("frontend/public/example-deck.json"))).cards().size());
    }

    @Test
    void readsAValidDeck() {
        Deck deck = read("\uFEFF" + deck(ATTRIBUTES, "{'name':' Zoë 🐉 ','group':'Dragon','stats':{'p':999999999,'s':0}}"));
        Card last = deck.cards().getLast();
        assertEquals("Zoë 🐉", last.name());
        assertEquals("Dragon", last.group());
        assertEquals(999_999_999, last.stat("p"));
        assertNull(deck.attributes().get(0).unit());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{'name':'Bad','stats':{'p':1}}                  | Card 13 (Bad): no value for s",
            "{'name':'Bad','stats':{'p':1,'s':null}}         | Card 13 (Bad): no value for s",
            "{'name':'Bad','stats':{'p':1,'s':1.5}}          | Card 13 (Bad): s must be a whole number from 0 to 999,999,999",
            "{'name':'Bad','stats':{'p':1,'s':'5'}}          | Card 13 (Bad): s must be a whole number from 0 to 999,999,999",
            "{'name':'Bad','stats':{'p':1,'s':-1}}           | Card 13 (Bad): s must be a whole number from 0 to 999,999,999",
            "{'name':'Bad','stats':{'p':1,'s':1000000000}}   | Card 13 (Bad): s must be a whole number from 0 to 999,999,999",
            "{'name':'Bad','stats':{'p':1,'s':99999999999999999999}} | Card 13 (Bad): s must be a whole number from 0 to 999,999,999",
            "{'name':'Bad','stats':{'p':1,'s':1,'x':1}}      | Card 13 (Bad): \"x\" isn't one of the attributes",
            "{'name':'Bad'}                                  | Card 13 (Bad): the stats are missing",
            "{'name':'card1','stats':{'p':1,'s':1}}          | Card 13 (card1): another card has the same name",
            "{'stats':{'p':1,'s':1}}                         | Card 13: the name is missing",
            "{'name':'  ','stats':{'p':1,'s':1}}             | Card 13: the name is missing",
            "{'name':7,'stats':{'p':1,'s':1}}                | Card 13: the name must be text in quotes",
            "{'name':'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa','stats':{'p':1,'s':1}} | Card 13: the name is longer than 40 characters",
            "{'name':'a\\nb','stats':{'p':1,'s':1}}          | Card 13: the name has characters that can't be shown",
            "{'name':'a\\u202Eb','stats':{'p':1,'s':1}}      | Card 13: the name has characters that can't be shown",
            "null                                            | Card 13: the name is missing",
    })
    void cardProblemsSayWhichCardAndWhy(String card, String problem) {
        assertEquals(problem, problems(deck(ATTRIBUTES, card)).get(0));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{'id':'p','label':'Power'}                                | The deck needs 2 to 8 attributes, but has 1",
            "{'id':'p','label':'Power'},{'id':'p','label':'Speed'}     | Attribute 2: the id \"p\" is already used",
            "{'id':'p','label':'Power'},{'id':'s','label':'power'}     | Attribute 2: the label \"power\" is already used",
            "{'id':'p','label':'Power'},{'id':'a b','label':'Speed'}   | Attribute 2: the id can only have letters, numbers, - and _",
            "{'id':'p','label':'Power'},{'id':'s'}                     | Attribute 2: the label is missing",
            "{'id':'p','label':'Power'},null                           | Attribute 2: the id is missing",
    })
    void attributeProblemsAreExplained(String attributes, String problem) {
        assertEquals(problem, problems(deck(attributes)).get(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "7", "not json", "{'name':'X'", "{} {}", "{'name':'X','name':'Y'}"})
    void filesThatAreNotDecksAreRefused(String json) {
        assertEquals(1, problems(json).size());
    }

    @Test
    void syntaxErrorsSayWhere() {
        assertEquals(List.of("The file isn't valid JSON. Look around line 3."), problems("{\n'name':'X',\noops}"));
    }

    @Test
    void severalProblemsAreReportedTogetherUpToALimit() {
        assertEquals(List.of("The deck: the name is missing", "The deck needs a list of attributes",
                "The deck needs a list of cards"), problems("{}"));
        String[] bad = IntStream.range(0, 20).mapToObj(i -> "{'name':'Bad" + i + "','stats':{'p':1}}").toArray(String[]::new);
        List<String> many = problems(deck(ATTRIBUTES, bad));
        assertEquals(11, many.size());
        assertEquals("And 10 more", many.getLast());
    }

    /** Two attributes and 12 valid cards in rows 2 to 13, followed by any extra rows. */
    private static String csv(String... extraRows) {
        return "Card,Group,Power,Height (Inches)\n" + IntStream.rangeClosed(1, 12)
                .mapToObj(i -> "Card" + i + ",," + i + ",5\n").collect(Collectors.joining()) + String.join("\n", extraRows);
    }

    private static Deck readCsv(String csv) {
        return DeckReader.read(csv.getBytes(StandardCharsets.UTF_8), "My animals.CSV");
    }

    private static List<String> csvProblems(String csv) {
        return assertThrows(InvalidDeckException.class, () -> readCsv(csv)).problems();
    }

    @Test
    void theCsvExampleMatchesTheJsonOne() throws Exception {
        Deck json = DeckReader.read(Files.readAllBytes(Path.of("frontend/public/example-deck.json")), "a.json");
        Deck csv = DeckReader.read(Files.readAllBytes(Path.of("frontend/public/example-deck.csv")), "a.csv");
        assertEquals(json.attributes().stream().map(a -> a.label() + a.unit()).toList(),
                csv.attributes().stream().map(a -> a.label() + a.unit()).toList());
        for (int i = 0; i < json.cards().size(); i++) {
            Card expected = json.cards().get(i);
            Card actual = csv.cards().get(i);
            assertEquals(expected.name() + expected.group(), actual.name() + actual.group());
            assertEquals(json.attributes().stream().map(a -> expected.stat(a.id())).toList(),
                    csv.attributes().stream().map(a -> actual.stat(a.id())).toList());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "Zed,Cat,7,70                   | Zed       | 7       | 70",
            "\"Smith, \"\"Z\"\"\",,\"1,234,567\",5 | Smith, \"Z\" | 1234567 | 5",
            "Zed,,7.00,\"5'10\"\"\"           | Zed       | 7       | 70",
            "Zed,,7,5'10\"                  | Zed       | 7       | 70",
            "Zed,,7,5’0”,,                  | Zed       | 7       | 60",
    })
    void csvValuesAreReadAsSpreadsheetsWriteThem(String row, String name, int power, int height) {
        Deck deck = readCsv(csv(",,,", row, "", ",,,,"));
        assertEquals("My animals", deck.name());
        Card last = deck.cards().getLast();
        assertEquals(13, deck.cards().size());
        assertEquals(List.of(name, power, height),
                List.of(last.name(), last.stat(deck.attributes().get(0).id()), last.stat(deck.attributes().get(1).id())));
        assertEquals("inches", deck.attributes().get(1).unit());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "Bad,,1         | Row 14 (Bad): no value for Height",
            "Bad,,1.5,1     | Row 14 (Bad): Power must be a whole number from 0 to 999,999,999",
            "Bad,,1.000,1   | Row 14 (Bad): Power must be a whole number from 0 to 999,999,999",
            "Bad,,-1,1      | Row 14 (Bad): Power must be a whole number from 0 to 999,999,999",
            "Bad,,5'10,1    | Row 14 (Bad): Power must be a whole number from 0 to 999,999,999",
            "Bad,,1000000000,1 | Row 14 (Bad): Power must be a whole number from 0 to 999,999,999",
            "Bad,,1,5'12    | Row 14 (Bad): Height must be a whole number from 0 to 999,999,999",
            "card1,,1,1     | Row 14 (card1): another card has the same name",
            ",,1,1          | Row 14: the name is missing",
            "Bad,,1,000,1   | Row 14 has more columns than the headings",
            "\"Bad,,1,1     | Row 14 has a quote mark that is never closed",
    })
    void csvProblemsSayWhichRowAndWhy(String row, String problem) {
        assertEquals(List.of(problem), csvProblems(csv(row)));
    }

    @Test
    void csvFilesFromOtherCountriesWork() {
        String text = csv("Zoë,,1,1").replace("\n", "\r\n");
        for (String variant : List.of(text, text.replace(',', ';'), text.replace(',', '\t'), "\uFEFF" + text)) {
            assertEquals("Zoë", readCsv(variant).cards().getLast().name());
        }
        byte[] oldExcel = text.getBytes(java.nio.charset.Charset.forName("windows-1252"));
        assertEquals("Zoë", DeckReader.read(oldExcel, "a.csv").cards().getLast().name());
    }

    @Test
    void filesThatAreNotCsvDecksAreRefused() {
        assertEquals(List.of("The file is empty"), csvProblems(""));
        assertEquals(List.of("The file is empty"), csvProblems(",,\n\n"));
        assertEquals(List.of("The deck needs 2 to 8 attributes, but has 0", "The deck needs 12 to 100 cards, but has 0"),
                csvProblems("hello"));
        assertEquals("The deck needs 2 to 8 attributes, but has 1", csvProblems(csv().replaceAll(",[^,\n]*\n", "\n")).get(0));
        assertTrue(assertThrows(InvalidDeckException.class, () -> DeckReader.read(new byte[]{'P', 'K', 3, 4}, "a.xlsx"))
                .problems().get(0).contains("Save it as CSV"));
        assertTrue(csvProblems("x".repeat(DeckReader.MAX_BYTES + 1)).get(0).contains("256 KB"));
    }

    @Test
    void csvDecksAreNamedAfterTheFile() {
        byte[] file = csv().getBytes(StandardCharsets.UTF_8);
        assertEquals("My deck", DeckReader.read(file, ".csv").name());
        assertEquals("a".repeat(39), DeckReader.read(file, "a".repeat(39) + "🐉🐉.csv").name());
        assertEquals("ab", DeckReader.read(file, "a\u202Eb.csv").name());
    }

    @Test
    void hostileCsvFilesAreRefusedQuickly() {
        int half = DeckReader.MAX_BYTES / 2 - 10;
        for (String file : List.of(",a".repeat(half), "a\n".repeat(half), "a,".repeat(half / 2) + "\n" + "b\n".repeat(half / 2),
                "a,b" + " ".repeat(half) + "(", "\"\"".repeat(half))) {
            assertTimeout(java.time.Duration.ofSeconds(5), () -> csvProblems(file));
        }
    }

    @Test
    void hugeAndDeeplyNestedFilesAreRefused() {
        assertTrue(assertThrows(InvalidDeckException.class, () -> DeckReader.read(new byte[DeckReader.MAX_BYTES + 1]))
                .problems().get(0).contains("256 KB"));
        assertEquals(1, problems("[".repeat(100_000)).size());
        String[] cards = IntStream.range(0, 89).mapToObj(i -> "{'name':'Extra" + i + "','stats':{'p':1,'s':1}}").toArray(String[]::new);
        assertEquals(List.of("The deck needs 12 to 100 cards, but has 101"), problems(deck(ATTRIBUTES, cards)));
    }
}
