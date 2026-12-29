package toptrumps.socket;

import toptrumps.deck.Deck;
import toptrumps.deck.DeckLoader;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/** Plays over PuTTY or netcat. Will be removed once the web version can be played. */
public class GameServer {

    private static final int PORT = Integer.getInteger("port", 8888);
    private static final int PLAYERS = Integer.getInteger("players", 2);
    private static final int ROUND_LIMIT = 20;

    public static void main(String[] args) throws IOException {
        Deck deck = DeckLoader.builtIn("lotr");
        BlockingQueue<Client> waiting = new LinkedBlockingQueue<>();
        new Thread(() -> startGames(deck, waiting)).start();

        try (ServerSocket server = new ServerSocket(PORT)) {
            System.out.println("Game running on port " + PORT + " for " + PLAYERS + " players");
            while (true) {
                Socket socket = server.accept();
                new Thread(() -> login(socket, waiting)).start();
            }
        }
    }

    private static void login(Socket socket, BlockingQueue<Client> waiting) {
        try {
            Client client = new Client(socket);
            if (client.login()) {
                waiting.add(client);
            } else {
                client.close();
            }
        } catch (IOException e) {
            System.out.println("Could not connect a player: " + e);
        }
    }

    /** Starts a game each time enough players have logged in. */
    private static void startGames(Deck deck, BlockingQueue<Client> waiting) {
        try {
            while (true) {
                List<Client> players = new ArrayList<>();
                while (players.size() < PLAYERS) {
                    players.add(waiting.take());
                }
                new Thread(new SocketGame(deck, players, ROUND_LIMIT)).start();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
