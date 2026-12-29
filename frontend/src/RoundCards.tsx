import { PlayingCard } from './PlayingCard'
import type { LobbyState, Round } from './types'

/** Everyone's whole cards from a round, winner first, with the stat that was picked highlighted. */
export function RoundCards({ state, round }: { state: LobbyState; round: Round }) {
  const cards = [...round.cards].sort((a, b) =>
    Number(b.playerId === round.winnerId) - Number(a.playerId === round.winnerId))
  return (
    <ul className={cards.length > 4 ? 'reveal many' : 'reveal'}>
      {cards.map(({ playerId, name, card }) => (
        <li key={playerId} className={playerId === round.winnerId ? 'won' : ''}>
          <PlayingCard card={card} attributes={state.game?.attributes ?? []}
            owner={playerId === state.you ? 'You' : name} highlight={round.selection.attributeId} />
        </li>
      ))}
    </ul>
  )
}

export function describeRound(state: LobbyState, round: Round): { title: string; detail: string } {
  const nameOf = (id: string) => round.cards.find(c => c.playerId === id)?.name ?? ''
  const label = state.game?.attributes.find(a => a.id === round.selection.attributeId)?.label ?? ''
  const picker = round.pickedById === state.you ? 'You' : nameOf(round.pickedById)
  const rule = round.selection.direction === 'HIGH' ? 'highest wins' : 'lowest wins'
  const pick = round.timedOut
    ? `${picker} ran out of time, so ${label.toLowerCase()} was picked at random, ${rule}.`
    : `${picker} picked ${label.toLowerCase()}, ${rule}.`

  const out = round.eliminatedIds.map(id => id === state.you ? 'You are' : `${nameOf(id)} is`)
  const title = round.winnerId === null ? "It's a tie, so the cards go to the pile"
    : round.winnerId === state.you ? 'You won the round' : `${nameOf(round.winnerId)} won the round`
  return { title, detail: [pick, ...out.map(o => `${o} out of cards.`)].join(' ') }
}
