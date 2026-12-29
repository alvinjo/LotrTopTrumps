package toptrumps.deck;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.*;

class DeckLoaderTest {

    private static Deck read(String json) {
        return DeckLoader.read(new StringReader(json));
    }

    private static int height(String name) {
        return DeckLoader.builtIn("lotr").cards().stream()
                .filter(c -> c.name().equals(name)).findFirst().orElseThrow().stat("height");
    }

    @Test
    void loadsTheLotrDeck() {
        Deck deck = DeckLoader.builtIn("lotr");
        assertEquals("Lord of the Rings", deck.name());
        assertEquals(6, deck.attributes().size());
        assertEquals(31, deck.cards().size());
    }

    @Test
    void lotrHeightsAreInInches() {
        assertEquals(46, height("Frodo Baggins"));
        assertEquals(69, height("Gandalf The White"));
        assertEquals(70, height("Legolas"));
        assertEquals(184, height("Treebeard"));
    }

    @Test
    void unknownBuiltInDeckIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> DeckLoader.builtIn("nope"));
    }

    @Test
    void readsAnyAttributes() {
        Deck deck = read("""
                {"name":"Cars","attributes":[{"id":"speed","label":"Top speed","unit":"mph"}],
                 "cards":[{"name":"Mini","stats":{"speed":90}}]}""");
        assertEquals(90, deck.cards().get(0).stat("speed"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "not json",
            "[]",
            "{}",
            "{'name':'X','attributes':[],'cards':[{'name':'A','stats':{}}]}",
            "{'name':'X','attributes':[{'id':'p','label':'P'}],'cards':[]}",
            "{'name':'X','attributes':[{'id':'p','label':'P'}],'cards':[{'name':'A','stats':{}}]}",
            "{'name':'X','attributes':[{'id':'p','label':'P'}],'cards':[{'name':'A','stats':{'p':1.5}}]}",
            "{'name':'X','attributes':[{'id':'p','label':'P'}],'cards':[{'name':'A','stats':{'p':null}}]}",
            "{'name':'X','attributes':[{'id':'p','label':'P'}],'cards':[null]}",
            "{'name':'X','attributes':[null],'cards':[{'name':'A','stats':{'p':1}}]}",
            "{'name':'X','attributes':[{'id':'p','label':'P'}],'cards':[{'name':'A','stats':{'p':1,'q':2}}]}",
            "{'name':'X','attributes':[{'id':'p','label':'P'}],'cards':[{'name':'A','stats':{'p':1}},{'name':'A','stats':{'p':2}}]}"
    })
    void brokenDecksAreRefused(String json) {
        assertThrows(IllegalArgumentException.class, () -> read(json.replace('\'', '"')));
    }
}
