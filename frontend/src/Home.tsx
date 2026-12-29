import { useEffect, useState, type FormEvent } from 'react'
import { createLobby, getLobbies, joinLobby } from './api'
import type { LobbySettings, LobbySummary, Seat } from './types'

const NAME_KEY = 'name'
const REFRESH_MILLIS = 5000
const DEFAULT_SETTINGS: LobbySettings = {
  players: 2, deckId: 'lotr', roundLimit: 20, visibility: 'PRIVATE', allowLow: true,
}

interface Props {
  inviteCode: string | null
  notice: string | null
  onSeat: (seat: Seat) => void
  onCancelInvite: () => void
}

export function Home({ inviteCode, notice, onSeat, onCancelInvite }: Props) {
  const [name, setName] = useState(() => localStorage.getItem(NAME_KEY) ?? '')
  const [code, setCode] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function sit(getSeat: () => Promise<Seat>) {
    if (!name.trim()) {
      setError('Enter a name first')
      document.getElementById('name')?.focus()
      return
    }
    setBusy(true)
    setError(null)
    try {
      const seat = await getSeat()
      localStorage.setItem(NAME_KEY, name.trim())
      onSeat(seat)
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  const join = (lobbyCode: string) => sit(() => joinLobby(lobbyCode, name))
  const submit = (action: () => void) => (event: FormEvent) => {
    event.preventDefault()
    action()
  }

  const nameField = (
    <label className="field">
      Your name
      <input id="name" value={name} maxLength={15} autoComplete="nickname" autoFocus
        onChange={e => setName(e.target.value)} />
    </label>
  )
  const messages = (
    <div role="alert">
      {error ? <p className="message">{error}</p> : notice && <p className="message">{notice}</p>}
    </div>
  )

  if (inviteCode) {
    return (
      <main className="home">
        <h1>You're invited to play</h1>
        <form className="panel" onSubmit={submit(() => join(inviteCode))}>
          <p>Lobby <strong className="code">{inviteCode}</strong></p>
          {nameField}
          {messages}
          <button className="primary" disabled={busy}>Join lobby</button>
          <button type="button" className="quiet" onClick={onCancelInvite}>Go to the home page</button>
        </form>
      </main>
    )
  }

  return (
    <main className="home">
      <h1>Top Trumps</h1>
      <p className="intro">Pick your card's best stat, beat everyone else's and take their cards. 2 to 6 players.</p>
      <form className="panel" onSubmit={submit(() => sit(() => createLobby(name, DEFAULT_SETTINGS)))}>
        {nameField}
        {messages}
        <button className="primary" disabled={busy}>Create a lobby</button>
      </form>

      <form className="panel inline" onSubmit={submit(() => join(code.trim()))}>
        <label className="field">
          Lobby code
          <input className="code" value={code} maxLength={6} autoComplete="off" autoCapitalize="characters"
            onChange={e => setCode(e.target.value.toUpperCase())} />
        </label>
        <button disabled={busy || !code.trim()}>Join</button>
      </form>

      <PublicLobbies busy={busy} onJoin={join} />
    </main>
  )
}

function PublicLobbies({ busy, onJoin }: { busy: boolean; onJoin: (code: string) => void }) {
  const [lobbies, setLobbies] = useState<LobbySummary[] | null>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let stopped = false
    const load = () => getLobbies().then(
      found => { if (!stopped) { setLobbies(found); setFailed(false) } },
      () => { if (!stopped) setFailed(true) },
    )
    load()
    const timer = setInterval(load, REFRESH_MILLIS)
    return () => { stopped = true; clearInterval(timer) }
  }, [])

  return (
    <section className="panel" aria-labelledby="public">
      <h2 id="public">Public lobbies</h2>
      {failed && <p className="muted">Can't load the list right now. Trying again.</p>}
      {!failed && lobbies === null && <p className="muted">Loading</p>}
      {!failed && lobbies?.length === 0 && (
        <p className="muted">Nobody is waiting right now. Create a lobby and make it public to get one started.</p>
      )}
      {!failed && lobbies !== null && lobbies.length > 0 && (
        <ul className="lobbies">
          {lobbies.map(lobby => (
            <li key={lobby.code}>
              <div>
                <strong>{lobby.host}'s lobby</strong>
                <span className="muted">
                  {lobby.deck}, {lobby.roundLimit === null ? 'no round limit' : `${lobby.roundLimit} rounds`}
                </span>
              </div>
              <span>{lobby.players} of {lobby.maxPlayers}</span>
              <button disabled={busy} onClick={() => onJoin(lobby.code)} aria-label={`Join ${lobby.host}'s lobby`}>Join</button>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
