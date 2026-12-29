# LotrTopTrumps
Lord Of The Rings Themed Top Trumps Game, played in the browser by 2 to 6 people.

# How to run
You need Java 21, Maven and Node 22 or newer.

1. Build the pages: `cd frontend`, then `npm install` and `npm run build`.
2. Go back to the main folder and start the server: `mvn spring-boot:run`.
3. Open http://localhost:8080 and create a lobby. Each tab is a separate player, so you can try it on your own with two tabs.

People on the same network can join at `http://<your computer's IP address>:8080`. Open the site at that address yourself so the invite link works for them too.

# Working on the front end
Leave the server running and use `npm run dev` in `frontend`. Then open http://localhost:5173, which updates as you save.

# Tests
- `mvn test` for the server.
- `npm run e2e` in `frontend` for the browser tests. They need Chrome and an up to date jar, so run `npm run build` and `mvn package` first.

# Decks
Decks are JSON files in `src/main/resources/decks`. Each one lists its own attributes, and every card needs a whole number for each of them. Add the file's name to `DeckCatalog` to make it available.

Hosts can also upload a deck in the same format to a private lobby. It is deleted when the lobby closes. See the [example](/frontend/public/example-deck.json).

See the [plan](/docs/web-version-plan.md) for what's next.
