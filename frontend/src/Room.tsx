import { useEffect, useState } from 'react'
import { GameScreen } from './GameScreen'
import { LobbyScreen } from './LobbyScreen'
import { ResultsScreen } from './ResultsScreen'
import type { Seat } from './types'
import { useLobby } from './useLobby'

/** Everything between taking a seat and leaving it. */
export function Room({ seat, onEnded }: { seat: Seat; onEnded: (reason: string) => void }) {
  const { state, timerEnds, connected, error, send } = useLobby(seat, onEnded)
  const [leftResults, setLeftResults] = useState(false)
  const phase = state?.phase

  useEffect(() => {
    if (phase === 'PLAYING') setLeftResults(false)
  }, [phase])

  if (!state) {
    return <main className="home"><p className="muted">Joining lobby {seat.code}</p></main>
  }

  function leave() {
    if (phase !== 'PLAYING' || confirm('Leave the game? Your cards will be out of play.')) {
      send({ type: 'leave' })
    }
  }

  // Someone who joined after the game has no results to look at
  const outcome = state.game?.outcome
  const played = outcome?.standings.some(s => s.playerId === state.you)

  let screen
  if (state.phase === 'PLAYING' && state.game) {
    screen = <GameScreen state={state} game={state.game} timerEnds={timerEnds} canAct={connected} send={send} />
  } else if (state.game && outcome && played && !leftResults) {
    screen = <ResultsScreen state={state} game={state.game} outcome={outcome} canAct={connected} send={send}
      onBackToLobby={() => setLeftResults(true)} />
  } else {
    screen = <LobbyScreen seat={seat} state={state} canAct={connected} send={send} />
  }

  return (
    <>
      <header className="bar">
        <span>Lobby <strong className="code">{state.code}</strong></span>
        <button className="quiet" onClick={leave} disabled={!connected}>Leave</button>
      </header>
      <div className="toasts" role="alert">
        {!connected && <p className="message">Connection lost. Trying to get you back in.</p>}
        {connected && error && <p className="message">{error}</p>}
      </div>
      {screen}
    </>
  )
}
