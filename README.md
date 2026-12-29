# LotrTopTrumps
Lord Of The Rings Themed Top Trumps Game

# How to run
1. Clone the repo using Git.
2. Run the `toptrumps.socket.GameServer` class with Java 21. It starts a 2 player game by default. For 3 to 6 players, add the VM option `-Dplayers=4`.
3. Make a telnet connection using [PuTTY](https://putty.org/) with the following configuration.
![Connecting1](/connect1.JPG)
Alternatively use netcat (unix) from the terminal `nc localhost 8888`
4. Enter a username. Once all players are connected, the game will start and instructions will be provided.
![Connecting2](/connect2.JPG)

# Decks
Decks are JSON files in `src/main/resources/decks`. Each one lists its own attributes, and every card needs a whole number for each of them.

# Web version
The server for the web version is `toptrumps.Application`, or `mvn spring-boot:run`. It runs on port 8080 and has no pages yet.

See the [plan](/docs/web-version-plan.md).
