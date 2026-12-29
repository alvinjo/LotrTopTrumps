package toptrumps.socket;

import toptrumps.deck.Attribute;
import toptrumps.deck.Card;
import toptrumps.deck.Deck;
import toptrumps.game.Direction;
import toptrumps.game.Game;
import toptrumps.game.Outcome;
import toptrumps.game.RoundResult;
import toptrumps.game.Selection;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/** Runs one game on a single thread, so nothing here needs to be synchronized. */
class SocketGame implements Runnable {

    private final Deck deck;
    private final Map<String, Client> clients = new LinkedHashMap<>(); //by player id, as usernames may clash
    private final Game game;

    SocketGame(Deck deck, List<Client> players, int roundLimit) {
        this.deck = deck;
        for (Client client : players) {
            clients.put("player" + (clients.size() + 1), client);
        }
        game = new Game(deck, List.copyOf(clients.keySet()), roundLimit, new Random());
    }

    @Override
    public void run() {
        try {
            while (!game.isOver()) {
                playTurn();
                dropDisconnectedPlayers();
            }
            game.outcome().ifPresent(this::showOutcome);
        } finally {
            clients.values().forEach(Client::close);
        }
    }

    private void playTurn() {
        String player = game.currentPlayer().orElseThrow();
        for (String p : game.activePlayers()) {
            Client client = clients.get(p);
            client.send(p.equals(player) ? "\nMy turn" : "\n" + name(player) + " is making a move");
            client.send("You have " + game.cardCount(p) + " card/s");
            game.topCard(p).ifPresent(card -> client.send(describe(card)));
        }
        Optional<Selection> selection = askForSelection(clients.get(player));
        if (selection.isPresent()) {
            showResult(game.play(player, selection.get()));
        } else {
            drop(player);
        }
    }

    private Optional<Selection> askForSelection(Client client) {
        StringBuilder prompt = new StringBuilder("\nSelect attribute to compare\n");
        for (int i = 0; i < deck.attributes().size(); i++) {
            prompt.append(i + 1).append(") ").append(deck.attributes().get(i).label()).append("  ");
        }
        prompt.append("\nFollowed by high(H) or low(L), separated by a space e.g. 1 H");
        while (true) {
            client.send(prompt.toString());
            Optional<String> line = client.readLine();
            if (line.isEmpty()) {
                return Optional.empty();
            }
            Optional<Selection> selection = parse(line.get());
            if (selection.isPresent()) {
                return selection;
            }
            client.send("Bad input. Try again.");
        }
    }

    private Optional<Selection> parse(String line) {
        String[] words = line.toLowerCase(Locale.ROOT).split("\\s+");
        if (words.length != 2 || !words[1].matches("h|high|l|low")) {
            return Optional.empty();
        }
        Direction direction = words[1].startsWith("h") ? Direction.HIGH : Direction.LOW;
        for (int i = 0; i < deck.attributes().size(); i++) {
            if (words[0].equals(String.valueOf(i + 1))) {
                return Optional.of(new Selection(deck.attributes().get(i).id(), direction));
            }
        }
        return Optional.empty();
    }

    private void showResult(RoundResult result) {
        String attribute = result.selection().attributeId();
        String label = deck.attributes().stream().filter(a -> a.id().equals(attribute)).findFirst().orElseThrow().label();
        StringBuilder table = new StringBuilder("\n" + label + " (" + result.selection().direction().name().toLowerCase(Locale.ROOT) + ")");
        result.cards().forEach((p, card) ->
                table.append(String.format("%n%-17s%-25s%d", name(p), card.name(), card.stat(attribute)).replace("\r", "")));

        result.cards().keySet().forEach(p -> {
            Client client = clients.get(p);
            client.send(table.toString());
            if (result.winner().isEmpty()) {
                client.send("\nThe best cards tied! Everyone's top card is added to the card pile.");
            } else if (result.winner().get().equals(p)) {
                client.send("\nYou won! The cards have been added to your deck.");
            } else {
                client.send("\n" + name(result.winner().get()) + " won! You lost a card!");
            }
            if (result.eliminated().contains(p)) {
                client.send("\n##### You ran out of cards! #####");
            }
        });
    }

    private void dropDisconnectedPlayers() {
        for (String player : game.activePlayers()) {
            if (!clients.get(player).isConnected()) {
                drop(player);
            }
        }
    }

    private void drop(String player) {
        if (game.isOver()) {
            return;
        }
        game.removePlayer(player);
        game.activePlayers().forEach(p ->
                clients.get(p).send("\n" + name(player) + " left the game! Their cards are out of play."));
    }

    private void showOutcome(Outcome outcome) {
        clients.forEach((p, client) -> {
            if (outcome.reason() == Outcome.Reason.ROUND_LIMIT) {
                client.send("\n##### ROUND LIMIT REACHED #####");
            }
            if (outcome.winner().isEmpty()) {
                client.send("\n##### It was a draw! #####");
            } else if (outcome.winner().get().equals(p)) {
                client.send("\n##### You win the game! #####");
            } else {
                client.send("\n##### " + name(outcome.winner().get()) + " won #####");
            }
        });
    }

    private String describe(Card card) {
        StringBuilder text = new StringBuilder("\n" + card.name());
        if (card.group() != null) {
            text.append(" (").append(card.group()).append(")");
        }
        for (Attribute attribute : deck.attributes()) {
            text.append("\n  ").append(attribute.label()).append(": ").append(card.stat(attribute.id()));
            if (attribute.unit() != null) {
                text.append(" ").append(attribute.unit());
            }
        }
        return text.toString();
    }

    private String name(String player) {
        return clients.get(player).username();
    }
}
