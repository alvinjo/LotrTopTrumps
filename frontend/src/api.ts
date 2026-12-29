import type { Deck, DeckSummary, LobbySettings, LobbySummary, Seat } from './types'

export class RequestError extends Error {
  /** Everything wrong with a deck that was refused. */
  readonly problems: string[]

  constructor(message: string, problems: string[] = []) {
    super(message)
    this.problems = problems
  }
}

async function request(path: string, options?: RequestInit): Promise<Response> {
  let response: Response
  try {
    response = await fetch(path, options)
  } catch {
    throw new RequestError("Can't reach the server. Check your connection and try again.")
  }
  if (!response.ok) {
    const error = await response.json().catch(() => null)
    throw new RequestError(error?.message ?? 'Something went wrong. Try again.', error?.problems)
  }
  return response
}

const get = async <T>(path: string, headers?: HeadersInit): Promise<T> => (await request(path, { headers })).json()

const post = async <T>(path: string, body: unknown): Promise<T> => (await request(path, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
})).json()

const lobbyPath = (code: string) => `/api/lobbies/${encodeURIComponent(code)}`

export const getDecks = () => get<DeckSummary[]>('/api/decks')
export const getLobbies = () => get<LobbySummary[]>('/api/lobbies')
export const createLobby = (name: string, settings: LobbySettings) => post<Seat>('/api/lobbies', { name, settings })
export const joinLobby = (code: string, name: string) => post<Seat>(`${lobbyPath(code)}/players`, { name })
export const getLobbyDeck = (seat: Seat) => get<Deck>(`${lobbyPath(seat.code)}/deck`, { 'X-Player-Token': seat.token })

export async function uploadDeck(seat: Seat, file: File): Promise<void> {
  await request(`${lobbyPath(seat.code)}/deck?file=${encodeURIComponent(file.name)}`, {
    method: 'POST',
    headers: { 'X-Player-Token': seat.token, 'Content-Type': 'application/octet-stream' },
    body: file,
  })
}
