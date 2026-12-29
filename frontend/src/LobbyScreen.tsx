import { useEffect, useRef, useState } from 'react'
import { getDecks } from './api'
import { DeckPreview } from './DeckPreview'
import { DeckUpload } from './DeckUpload'
import { RemoveButton } from './RemoveButton'
import type { ClientMessage, DeckSummary, LobbySettings, LobbyState, Seat } from './types'

const UPLOADED_DECK = 'uploaded'

interface Props {
  seat: Seat
  state: LobbyState
  canAct: boolean
  send: (message: ClientMessage) => void
}

export function LobbyScreen({ seat, state, canAct, send }: Props) {
  const isHost = state.you === state.hostId
  const host = state.players.find(p => p.id === state.hostId)
  const emptySeats = Math.max(0, state.settings.players - state.players.length)
  const enough = state.players.length >= 2

  return (
    <main className="lobby">
      <section className="panel" aria-labelledby="players">
        <h1 id="players">Players</h1>
        <ul className="seats">
          {state.players.map(p => (
            <li key={p.id} className={p.connected ? '' : 'away'}>
              <strong>{p.name}</strong>
              <span className="muted">
                {[p.id === state.you && 'You', p.id === state.hostId && 'Host', !p.connected && 'Reconnecting']
                  .filter(Boolean).join(', ')}
              </span>
              {isHost && p.id !== state.you && <RemoveButton player={p} disabled={!canAct} send={send} />}
            </li>
          ))}
          {Array.from({ length: emptySeats }, (_, i) => <li key={i} className="empty">Empty seat</li>)}
        </ul>
        <Invite code={state.code} />
      </section>

      <section className="panel" aria-labelledby="settings">
        <h2 id="settings">Game settings</h2>
        <Settings state={state} disabled={!isHost || !canAct}
          onChange={settings => send({ type: 'settings', settings })} />
        <p className="muted">
          Comparing {state.deck.attributes.map(a => a.label.toLowerCase()).join(', ')}.
        </p>
        <DeckPreview seat={seat} summary={state.deck} />
        {isHost && <DeckUpload seat={seat} isPublic={state.settings.visibility === 'PUBLIC'} disabled={!canAct} />}
        {isHost ? (
          <>
            <button className="primary" disabled={!canAct || !enough} onClick={() => send({ type: 'start' })}>
              Start game
            </button>
            {!enough && <p className="muted">You need at least 2 players. Share the invite link to fill a seat.</p>}
          </>
        ) : <p>Waiting for {host?.name} to start the game.</p>}
      </section>
    </main>
  )
}

function Settings({ state, disabled, onChange: change }: {
  state: LobbyState
  disabled: boolean
  onChange: (change: Partial<LobbySettings>) => void
}) {
  const { settings } = state
  const [decks, setDecks] = useState<DeckSummary[]>([])
  useEffect(() => { getDecks().then(setDecks, () => {}) }, [])

  return (
    <fieldset className="settings" disabled={disabled}>
      <label className="field">
        Players
        <select value={settings.players} onChange={e => change({ players: Number(e.target.value) })}>
          {[2, 3, 4, 5, 6].map(n => <option key={n} disabled={n < state.players.length}>{n}</option>)}
        </select>
      </label>
      <label className="field">
        Deck
        <select value={settings.deckId} onChange={e => change({ deckId: e.target.value })}>
          {decks.length === 0 && settings.deckId !== UPLOADED_DECK &&
            <option value={settings.deckId}>{state.deck.name}</option>}
          {decks.map(d => <option key={d.id} value={d.id}>{d.name}</option>)}
          {state.uploadedDeck !== null &&
            <option value={UPLOADED_DECK} disabled={settings.visibility === 'PUBLIC'}>{state.uploadedDeck}</option>}
        </select>
      </label>
      <label className="field">
        Rounds
        <select value={settings.roundLimit ?? 'none'}
          onChange={e => change({ roundLimit: e.target.value === 'none' ? null : Number(e.target.value) })}>
          {[10, 20, 30].map(n => <option key={n}>{n}</option>)}
          <option value="none">No limit</option>
        </select>
      </label>
      <label className="field">
        Players can pick
        <select value={settings.allowLow ? 'both' : 'high'}
          onChange={e => change({ allowLow: e.target.value === 'both' })}>
          <option value="both">High or low</option>
          <option value="high">High only</option>
        </select>
      </label>
      <label className="field">
        Who can join
        <select value={settings.visibility}
          onChange={e => change({ visibility: e.target.value as LobbySettings['visibility'] })}>
          <option value="PRIVATE">Anyone with the link</option>
          <option value="PUBLIC" disabled={settings.deckId === UPLOADED_DECK}>Anyone, listed publicly</option>
        </select>
      </label>
    </fieldset>
  )
}

function Invite({ code }: { code: string }) {
  const link = `${location.origin}/join/${code}`
  const input = useRef<HTMLInputElement>(null)
  const [copied, setCopied] = useState(false)

  async function copy() {
    try {
      await navigator.clipboard.writeText(link)
      setCopied(true)
      setTimeout(() => setCopied(false), 2000)
    } catch {
      input.current?.select() // copying isn't allowed here, so make it easy to do by hand
    }
  }

  return (
    <div className="inline">
      <label className="field">
        Invite link
        <input ref={input} readOnly value={link} onFocus={e => e.target.select()} />
      </label>
      <button onClick={copy}>{copied ? 'Copied' : 'Copy'}</button>
    </div>
  )
}
