import type { DeckSummary, LobbySettings, LobbySummary, Seat } from './types'

async function request<T>(path: string, body?: unknown): Promise<T> {
  let response: Response
  try {
    response = await fetch(path, body === undefined ? undefined : {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    })
  } catch {
    throw new Error("Can't reach the server. Check your connection and try again.")
  }
  if (!response.ok) {
    const error = await response.json().catch(() => null)
    throw new Error(error?.message ?? 'Something went wrong. Try again.')
  }
  return response.json()
}

export const getDecks = () => request<DeckSummary[]>('/api/decks')
export const getLobbies = () => request<LobbySummary[]>('/api/lobbies')
export const createLobby = (name: string, settings: LobbySettings) =>
  request<Seat>('/api/lobbies', { name, settings })
export const joinLobby = (code: string, name: string) =>
  request<Seat>(`/api/lobbies/${encodeURIComponent(code)}/players`, { name })
