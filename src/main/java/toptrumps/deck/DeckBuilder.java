package toptrumps.deck;

import com.google.gson.Gson;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static toptrumps.constants.Constants.CARD_FILE;

public class DeckBuilder {

    private static List<Card> deck = new ArrayList<>();

    private static Gson gson = new Gson();

    public static List<Card> getDeck(){
        if(deck.isEmpty()){
            return buildDeckFromFile();
        }
        return deck;
    }

    private static List<Card> buildDeckFromFile(){
        InputStream cardFile = DeckBuilder.class.getResourceAsStream(CARD_FILE);
        if(cardFile == null){
            throw new IllegalStateException("Card file not found in resources: " + CARD_FILE);
        }
        try(BufferedReader br = new BufferedReader(new InputStreamReader(cardFile, StandardCharsets.UTF_8))){
            String line = br.readLine();
            while(line != null){
                deck.add(gson.fromJson(line, Card.class));
                line = br.readLine();
            }
        }catch(IOException e){
            System.out.println(e.toString());
        }
        return deck;
    }

}