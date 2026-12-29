import { formatStat } from './formatStat'
import type { LobbyState, Round } from './types'

/** Everyone's cards from a round, compared on the stat that was picked. */
export function RoundCards({ state, round }: { state: LobbyState; round: Round }) {
  const attribute = state.game?.attributes.find(a => a.id === round.selection.attributeId)
  return (
    <ul className="reveal">
      {attribute && round.cards.map(({ playerId, name, card }) => {
        const { value, unit } = formatStat(card, attribute)
        return (
          <li key={playerId} className={playerId === round.winnerId ? 'won' : ''}>
            <span className="who">{playerId === state.you ? 'You' : name}</span>
            <strong>{card.name}</strong>
            <span className={value.length > 7 ? 'big long' : 'big'}>{value}</span>
            <span className="stat">{unit ?? attribute.label}</span>
          </li>
        )
      })}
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
