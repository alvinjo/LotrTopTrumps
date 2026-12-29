import { formatStat } from './formatStat'
import type { Attribute, Card, Direction } from './types'

interface Props {
  card: Card
  attributes: Attribute[]
  allowLow: boolean
  /** Shows buttons to pick a stat when given. */
  onPick?: (attributeId: string, direction: Direction) => void
}

export function PlayingCard({ card, attributes, allowLow, onPick }: Props) {
  return (
    <article className="card" aria-label={`Your card: ${card.name}`}>
      <header>
        <h2>{card.name}</h2>
        {card.group && <p>{card.group}</p>}
      </header>
      <ul>
        {attributes.map(a => {
          const { value, unit } = formatStat(card, a)
          return (
            <li key={a.id}>
              <span className="stat">
                <span>{a.label}</span>
                <span className="value">{value}{unit && <small> {unit}</small>}</span>
              </span>
              {onPick && (
                <span className="picks">
                  <button onClick={() => onPick(a.id, 'HIGH')} aria-label={`${a.label}, highest wins`}>
                    {allowLow ? 'High' : 'Pick'}
                  </button>
                  {allowLow && (
                    <button onClick={() => onPick(a.id, 'LOW')} aria-label={`${a.label}, lowest wins`}>Low</button>
                  )}
                </span>
              )}
            </li>
          )
        })}
      </ul>
    </article>
  )
}
