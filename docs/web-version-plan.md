# Web version plan

A website where people create or join lobbies and play Top Trumps in the browser, using the
Lord of the Rings deck, other built-in decks, or a deck the host uploads.

## Decisions

| Topic | Decision |
|---|---|
| Stack | Spring Boot (Java 21) and React with TypeScript |
| Players | Guests only, no accounts |
| Finding games | Public lobby list and invite links |
| Players per game | 2 to 6 |
| Turn timer | 20 seconds, then a random attribute and high/low is picked |
| Disconnects | 35 seconds to come back, then the player is dropped and their cards are removed from play |
| Uploaded decks | Text only, private lobbies only, deleted with the lobby |
| Storage | In memory, no database |
| Audience | Public, open to strangers |
| Socket version (PuTTY/netcat) | Retired |

## Game rules

Unchanged from the current game:

- The deck is shuffled and dealt as evenly as possible.
- On their turn, a player picks an attribute and high or low. The best top card wins.
- The winner takes the other top cards and any cards in the pile. Their own card goes to the back.
- If the best cards tie, every top card goes to the pile and the same player picks again.
- After a win, the turn passes to the next player in order, whoever won.
- A player with no cards is out. The last player left wins.
- At the round limit, the player with the most cards wins. Equal most is a draw.

New:

- A disconnected player keeps their seat for 35 seconds. If their turn comes up, the normal
  20 second timer applies and a random pick is made for them.
- Leaving on purpose drops the player straight away.
- A dropped player's cards are removed from play. Cards already in the pile stay there.
- After each round the cards stay up until everyone who played it presses Continue, or for 30
  seconds at most.
- Two players in the same lobby can't use the same name.
- If the last cards tie and nobody has any left, the game is a draw.

## Host settings

| Setting | Options | Default |
|---|---|---|
| Players | 2 to 6 | 2 |
| Deck | Any built-in deck, or an upload (private only) | Lord of the Rings |
| Round limit | 10, 20, 30 or none | 20 |
| Picks | High or low, or high only | High or low |
| Visibility | Public or private | Private |

"None" still ends at 200 rounds, so a game can't run forever. Settings lock when the game starts.
If the host leaves, the longest-waiting player becomes host. The host can start with 2 or more
players, even if the lobby isn't full. Lobbies unused for 15 minutes outside a game are closed.

## Architecture

```
Browser (React)  -- HTTP: lobby list, create, upload deck -->  Spring Boot
                 <-- WebSocket: actions and game updates  -->    LobbyService
                                                                   Lobby -> Game (engine)
```

- **Engine:** plain Java with no Spring, sockets or threads. An action goes in, and the new state
  and events come out. This makes it easy to test.
- **Lobby:** owns one `Game`, its players and its timers. Actions, timeouts and disconnects for a
  lobby are handled one at a time, so the races in the threaded version can't return.
- **Timers:** each one carries the turn it was set for, so a late timer can't act on a later turn.
- **Hidden cards:** a browser gets only its own top card and everyone's card counts. Other cards
  are sent at the reveal.
- **Seats:** joining returns a random private token, kept in the browser and used to reconnect.
- **One server:** lobbies live in memory, so the site runs as a single instance. A deploy stops
  new games and waits for current ones to finish, up to a time limit.

### Messages

Listing, creating and joining lobbies are HTTP requests:

| Request | What it does |
|---|---|
| `GET /api/decks` | built-in decks |
| `GET /api/lobbies` | public lobbies with room |
| `POST /api/lobbies` | create a lobby, returns a seat (code, player id, token) |
| `POST /api/lobbies/{code}/players` | join a lobby, returns a seat |
| `GET /api/lobbies/{code}/deck` | every card in the lobby's deck (needs the token) |
| `POST /api/lobbies/{code}/deck` | upload a deck (host only, needs the token) |

Everything else goes over the WebSocket at `/ws`:

| Browser to server | Server to browser |
|---|---|
| `connect` (lobby code and token), also used to reconnect | `state`: everything this player may see, sent after every change |
| `settings` (only those changing), `start` (also a rematch) | `error`: why something was refused |
| `pick` (attribute and direction), `continue`, `kick` (player id, host only), `leave` | |

The server closes a socket with code 4000 when the browser should not reconnect.

The server checks every message: is it this player's turn, is the attribute in the deck, is the
sender the host. After a reconnect it sends the full current state.

### Deck format

```json
{
  "name": "Lord of the Rings",
  "attributes": [
    { "id": "age", "label": "Age", "unit": "years" }
  ],
  "cards": [
    { "name": "Aragorn", "group": "Human", "stats": { "age": 88 } }
  ]
}
```

A unit of `inches` is shown as feet and inches, such as 5'9".

Upload limits: 256 KB, 2 to 8 attributes, 12 to 100 cards, whole-number stats from 0 to 999,999,999, unique card names of
up to 40 characters, and a value for every attribute on every card. Errors name the card and field.

## Screens

1. **Home:** enter a name, create a lobby, browse public lobbies, or open an invite link.
2. **Lobby:** players, settings, invite link, deck preview and start button.
3. **Game:** your card, high/low picks, countdown, players with card counts, pile size and reveal.
4. **Results:** final standings and rematch.

All of them must work on phones and with a keyboard.

## Build steps

### 1. Game engine (done)
- Move to Java 21 and pin the test library versions.
- Replace the static state in `Game`, `Battle`, `DeckManager` and `DeckBuilder` with objects.
- Replace the fixed attributes in `Card` and `Stats` with ones defined by the deck.
- Convert the LOTR cards to the new format and fix their heights (see below).
- **Done when:** tests cover every rule above, and simulated games with 2 to 6 players always
  finish with every card accounted for.

### 2. Lobbies and WebSockets (done)
- Add Spring Boot, the lobby list, create, join, leave, host changes, reconnecting and timers.
- Remove empty lobbies, and lobbies that sit unused.
- **Done when:** automated clients can play full games in several lobbies at once, including
  timeouts, disconnects at 34 and 36 seconds, and two actions arriving together.

### 3. Front end (done)
- Build the four screens and remove the old socket server.
- **Done when:** a browser test plays a full game with two players, including a refresh mid-game.
  It can be played with friends from here.

### 4. Deck uploads (done)
- Upload, checks, preview, a downloadable example, and private lobbies only.
- **Done when:** valid decks play through, and broken, oversized or hostile files are refused with
  a clear message.

### 5. Going public
- CSV uploads, so decks can be made in a spreadsheet. (done)
- Rate limits on creating, joining, uploading and messages, plus caps on lobbies and connections. (done)
- Name filter and a kick button for the host. (done)
- HTTPS, allowed-origin checks, health check, error alerts, and metrics for lobbies and games.
  (written, but not yet run on a server: see [going live](going-live.md))
- Choose a host, then set up automatic builds and deploys. (written, not yet run)
- **Done when:** a load test at the lobby cap stays responsive and the limits hold.

## Heights in the LOTR deck

Heights look like feet and inches with the separator missing: Legolas is `510` (5'10") and Gandalf
is `59` (5'9"). Compared as numbers, Frodo at `310` (3'10") is taller than Gandalf. Step 1 converts
them all to inches.

## Not in the first version

Accounts, stats and history, saved or shared decks, card images, chat, computer players, and
running on more than one server.

## Before going public

The names of Lord of the Rings characters and places are likely to be protected. Check the
licensing position, or launch with an original deck, before opening the site to strangers.
