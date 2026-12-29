import { useEffect, useState } from 'react'
import { getLobbyDeck } from './api'
import { formatStat } from './formatStat'
import type { Deck, LobbyState, Seat } from './types'

/** Every card in the chosen deck, only fetched once someone wants to look. */
export function DeckPreview({ seat, summary }: { seat: Seat; summary: LobbyState['deck'] }) {
  const [open, setOpen] = useState(false)
  const [deck, setDeck] = useState<Deck | null>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    if (!open) return
    let stopped = false
    setDeck(null)
    setFailed(false)
    getLobbyDeck(seat).then(d => { if (!stopped) setDeck(d) }, () => { if (!stopped) setFailed(true) })
    return () => { stopped = true }
  }, [open, seat, summary.version])

  return (
    <details onToggle={e => setOpen(e.currentTarget.open)}>
      <summary>See all {summary.cards} cards</summary>
      {failed && <p className="muted">Can't load the cards. Close this and open it again to retry.</p>}
      {!failed && !deck && <p className="muted">Loading</p>}
      {deck && (
        <div className="table" tabIndex={0} role="region" aria-label={`Cards in ${deck.name}`}>
          <table>
            <thead>
              <tr><th scope="col">Card</th>{deck.attributes.map(a => <th key={a.id} scope="col">{a.label}</th>)}</tr>
            </thead>
            <tbody>
              {deck.cards.map(card => (
                <tr key={card.name}>
                  <th scope="row">{card.name}</th>
                  {deck.attributes.map(a => {
                    const { value, unit } = formatStat(card, a)
                    return <td key={a.id}>{value}{unit && ` ${unit}`}</td>
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </details>
  )
}
