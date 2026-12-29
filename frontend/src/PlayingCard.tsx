import { formatStat } from './formatStat'
import type { Attribute, Card, Direction } from './types'

interface Props {
  card: Card
  attributes: Attribute[]
  allowLow?: boolean
  /** Whose card it is, if it might not be yours. */
  owner?: string
  /** The id of a stat to make stand out. */
  highlight?: string
  /** Shows buttons to pick a stat when given. */
  onPick?: (attributeId: string, direction: Direction) => void
}

export function PlayingCard({ card, attributes, allowLow, owner, highlight, onPick }: Props) {
  return (
    <article className="card" aria-label={`${!owner || owner === 'You' ? 'Your card' : `${owner}'s card`}: ${card.name}`}>
      <header>
        {owner && <p className="who">{owner}</p>}
        <h2>{card.name}</h2>
        {card.group && <p>{card.group}</p>}
      </header>
      <ul>
        {attributes.map(a => {
          const { value, unit } = formatStat(card, a)
          return (
            <li key={a.id} aria-current={a.id === highlight || undefined}>
              <span className="stat">
                <span>{a.label}</span>
                <span className="value"><span>{value}</span>{unit && <small> {unit}</small>}</span>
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
