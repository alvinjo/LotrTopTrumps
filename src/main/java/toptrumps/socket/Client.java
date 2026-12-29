package toptrumps.socket;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Scanner;

/** One player's connection. */
class Client {

    private final Socket socket;
    private final Scanner in;
    private final PrintWriter out;
    private String username;

    Client(Socket socket) throws IOException {
        this.socket = socket;
        in = new Scanner(socket.getInputStream(), StandardCharsets.UTF_8);
        out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
    }

    /** Returns false if the player disconnects first. */
    boolean login() {
        while (true) {
            send("Enter username (1-15 alphanumeric characters): ");
            Optional<String> line = readLine();
            if (line.isEmpty()) {
                return false;
            }
            if (line.get().matches("[a-zA-Z0-9]{1,15}")) {
                username = line.get();
                send("Welcome " + username + ", waiting for other players");
                return true;
            }
            send("Bad username");
        }
    }

    String username() {
        return username;
    }

    void send(String message) {
        out.print(message.replace("\n", "\r\n") + "\r\n");
        out.flush();
    }

    /** Empty if the player has disconnected. */
    Optional<String> readLine() {
        try {
            return Optional.of(in.nextLine().trim());
        } catch (NoSuchElementException e) {
            return Optional.empty();
        }
    }

    boolean isConnected() {
        return !out.checkError();
    }

    void close() {
        try {
            socket.close();
        } catch (IOException e) {
            System.out.println("Could not close a connection: " + e);
        }
    }
}
