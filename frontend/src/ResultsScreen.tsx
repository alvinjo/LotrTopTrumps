import { describeRound, RoundCards } from './RoundCards'
import type { ClientMessage, Game, LobbyState, Outcome } from './types'

interface Props {
  state: LobbyState
  game: Game
  outcome: Outcome
  canAct: boolean
  send: (message: ClientMessage) => void
  onBackToLobby: () => void
}

const REASONS: Record<Outcome['reason'], string> = {
  LAST_PLAYER_LEFT: 'Nobody else is left in the game.',
  NOBODY_LEFT: 'The last cards tied, so nobody has any left.',
  ROUND_LIMIT: 'The round limit was reached.',
}

export function ResultsScreen({ state, game, outcome, canAct, send, onBackToLobby }: Props) {
  const isHost = state.you === state.hostId
  const host = state.players.find(p => p.id === state.hostId)
  const winner = outcome.standings.find(s => s.playerId === outcome.winnerId)
  const title = outcome.winnerId === null ? "It's a draw"
    : outcome.winnerId === state.you ? 'You win!' : `${winner?.name} wins`

  return (
    <main className="results">
      <h1>{title}</h1>
      <p>{REASONS[outcome.reason]}</p>
      <ol className="standings panel" aria-label="Final standings">
        {outcome.standings.map(s => (
          <li key={s.playerId} className={s.playerId === outcome.winnerId ? 'won' : ''}>
            <strong>{s.playerId === state.you ? 'You' : s.name}</strong>
            <span>{s.cards} {s.cards === 1 ? 'card' : 'cards'}</span>
          </li>
        ))}
      </ol>
      <div className="actions">
        {isHost && (
          <button className="primary" disabled={!canAct || state.players.length < 2}
            onClick={() => send({ type: 'start' })}>Play again</button>
        )}
        <button onClick={onBackToLobby}>Back to lobby</button>
      </div>
      {isHost
        ? state.players.length < 2 && <p className="muted">Everyone else has left. Invite someone from the lobby.</p>
        : <p className="muted">{host?.name} can start another game.</p>}

      {game.lastRound && (
        <section aria-labelledby="last">
          <h2 id="last">Last round</h2>
          <p>{describeRound(state, game.lastRound).detail}</p>
          <RoundCards state={state} round={game.lastRound} />
        </section>
      )}
    </main>
  )
}
