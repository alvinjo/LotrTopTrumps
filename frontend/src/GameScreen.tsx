import { useEffect, useState } from 'react'
import { PlayingCard } from './PlayingCard'
import { RemoveButton } from './RemoveButton'
import { describeRound, RoundCards } from './RoundCards'
import type { ClientMessage, Direction, Game, LobbyState, Round } from './types'

interface Props {
  state: LobbyState
  game: Game
  timerEnds: number | null
  canAct: boolean
  send: (message: ClientMessage) => void
}

export function GameScreen({ state, game, timerEnds, canAct, send }: Props) {
  const [sent, setSent] = useState(false)
  useEffect(() => setSent(false), [state]) // the server has answered

  const myTurn = game.currentPlayerId === state.you
  useEffect(() => {
    if (!myTurn) return
    const title = document.title
    document.title = 'Your turn!'
    return () => { document.title = title }
  }, [myTurn])

  function pick(attributeId: string, direction: Direction) {
    setSent(true)
    send({ type: 'pick', attributeId, direction })
  }

  const revealing = game.currentPlayerId === null && game.lastRound !== null
  const current = state.players.find(p => p.id === game.currentPlayerId)

  return (
    <main className="game">
      <p className="facts">
        <span>Round {Math.min(game.roundsPlayed + (revealing ? 0 : 1), game.maxRounds)} of {game.maxRounds}</span>
        {game.pile > 0 && <span>{game.pile} cards in the pile</span>}
      </p>
      <ul className="players">
        {state.players.map(p => (
          <li key={p.id} aria-current={p.id === game.currentPlayerId || undefined}
            className={p.inGame ? (p.connected ? '' : 'away') : 'out'}>
            <strong>{p.id === state.you ? 'You' : p.name}</strong>
            <span>{!p.inGame ? 'Out' : `${p.cards} ${p.cards === 1 ? 'card' : 'cards'}`}</span>
            {p.inGame && !p.connected && <span className="muted">Reconnecting</span>}
          </li>
        ))}
      </ul>

      {revealing && game.lastRound ? (
        <Reveal state={state} game={game} round={game.lastRound} timerEnds={timerEnds}
          canAct={canAct && !sent} onContinue={() => { setSent(true); send({ type: 'continue' }) }} />
      ) : (
        <>
          <div className="turn">
            <h1 aria-live="polite">
              {myTurn ? 'Your turn' : `${current?.name} is picking`}
            </h1>
            {timerEnds !== null && <Countdown ends={timerEnds} />}
          </div>
          {game.yourCard
            ? <PlayingCard key={`${game.roundsPlayed}`} card={game.yourCard} attributes={game.attributes}
                allowLow={state.settings.allowLow} onPick={myTurn && canAct && !sent ? pick : undefined} />
            : <p className="panel">You're out of cards. Stay and watch how it ends.</p>}
        </>
      )}
      {state.you === state.hostId && state.players.length > 1 && (
        <details>
          <summary>Remove a player</summary>
          <div className="actions">
            {state.players.filter(p => p.id !== state.you).map(p =>
              <RemoveButton key={p.id} player={p} disabled={!canAct} withName send={send} />)}
          </div>
        </details>
      )}
    </main>
  )
}

function Reveal({ state, game, round, timerEnds, canAct, onContinue }: {
  state: LobbyState
  game: Game
  round: Round
  timerEnds: number | null
  canAct: boolean
  onContinue: () => void
}) {
  const { title, detail } = describeRound(state, round)
  const waitingFor = state.players.filter(p => game.waitingForIds.includes(p.id))
  return (
    <>
      <div className="turn" aria-live="polite">
        <h1>{title}</h1>
        <p>{detail}</p>
      </div>
      <RoundCards state={state} round={round} />
      <div className="continue">
        {game.waitingForIds.includes(state.you)
          ? <button className="primary" disabled={!canAct} onClick={onContinue}>Continue</button>
          : <p>Waiting for {waitingFor.map(p => p.name).join(', ')}</p>}
        {timerEnds !== null && (
          <p className="muted">Continues by itself in <Seconds ends={timerEnds} /></p>
        )}
      </div>
    </>
  )
}

function useSecondsLeft(ends: number): number {
  const [now, setNow] = useState(() => performance.now())
  useEffect(() => {
    const timer = setInterval(() => setNow(performance.now()), 200)
    return () => clearInterval(timer)
  }, [])
  return Math.max(0, Math.ceil((ends - now) / 1000))
}

function Seconds({ ends }: { ends: number }) {
  return <>{useSecondsLeft(ends)}</>
}

function Countdown({ ends }: { ends: number }) {
  const seconds = useSecondsLeft(ends)
  return <p className={seconds <= 5 ? 'countdown urgent' : 'countdown'} role="timer">{seconds}</p>
}
