// What the server sends. These match LobbyView.java and LobbyController.java.

export type Direction = 'HIGH' | 'LOW'
export type Visibility = 'PUBLIC' | 'PRIVATE'

export interface Attribute {
  id: string
  label: string
  unit: string | null
}

export interface Card {
  name: string
  group: string | null
  stats: Record<string, number>
}

export interface LobbySettings {
  players: number
  deckId: string
  roundLimit: number | null
  visibility: Visibility
  allowLow: boolean
}

export interface Player {
  id: string
  name: string
  connected: boolean
  inGame: boolean
  cards: number
}

export interface Round {
  round: number
  selection: { attributeId: string; direction: Direction }
  timedOut: boolean
  pickedById: string
  cards: { playerId: string; name: string; card: Card }[]
  winnerId: string | null
  eliminatedIds: string[]
}

export interface Outcome {
  reason: 'LAST_PLAYER_LEFT' | 'NOBODY_LEFT' | 'ROUND_LIMIT'
  winnerId: string | null
  standings: { playerId: string; name: string; cards: number }[]
}

export interface Game {
  /** Of the deck being played, as the host may have chosen another since. */
  attributes: Attribute[]
  roundsPlayed: number
  maxRounds: number
  currentPlayerId: string | null
  waitingForIds: string[]
  millisLeft: number | null
  yourCard: Card | null
  pile: number
  lastRound: Round | null
  outcome: Outcome | null
}

export interface LobbyState {
  type: 'state'
  code: string
  phase: 'WAITING' | 'PLAYING' | 'FINISHED'
  you: string
  hostId: string
  settings: LobbySettings
  /** The version changes whenever the cards might have. */
  deck: { version: number; name: string; attributes: Attribute[]; cards: number }
  uploadedDeck: string | null
  players: Player[]
  game: Game | null
}

export interface Seat {
  code: string
  playerId: string
  token: string
}

export interface LobbySummary {
  code: string
  host: string
  players: number
  maxPlayers: number
  deck: string
  roundLimit: number | null
}

export interface Deck {
  name: string
  attributes: Attribute[]
  cards: Card[]
}

export interface DeckSummary {
  id: string
  name: string
  attributes: Attribute[]
  cards: number
}

export type ClientMessage =
  /** Only has the settings to change, so quick changes can't undo each other. */
  | { type: 'settings'; settings: Partial<LobbySettings> }
  | { type: 'start' }
  | { type: 'pick'; attributeId: string; direction: Direction }
  | { type: 'continue' }
  | { type: 'kick'; playerId: string }
  | { type: 'leave' }
