import { useRef, useState, type ChangeEvent } from 'react'
import { RequestError, uploadDeck } from './api'
import type { Seat } from './types'

const MAX_BYTES = 256 * 1024 // also checked by the server

/** Lets the host use their own deck file. Uploading a deck also chooses it. */
export function DeckUpload({ seat, isPublic, disabled }: { seat: Seat; isPublic: boolean; disabled: boolean }) {
  const input = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<RequestError | null>(null)

  async function upload(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0]
    event.target.value = '' // so the same file can be chosen again once it's fixed
    if (!file) return
    setBusy(true)
    setError(null)
    try {
      if (file.size > MAX_BYTES) {
        throw new RequestError("That deck can't be used", ['The file is bigger than 256 KB'])
      }
      await uploadDeck(seat, file)
    } catch (e) {
      setError(e as RequestError)
    }
    setBusy(false)
  }

  return (
    <div className="upload">
      <div className="actions">
        <button disabled={disabled || busy || isPublic} onClick={() => input.current?.click()}>
          {busy ? 'Uploading' : 'Upload your own deck'}
        </button>
        <a href="/example-deck.csv" download>Download an example</a>
      </div>
      {!isPublic && (
        <p className="muted">
          Make it in a spreadsheet and save it as CSV, with one row for each card.
          {' '}<a href="/example-deck.json" download>JSON</a> works too.
        </p>
      )}
      <input ref={input} type="file" accept=".csv,.json,text/csv,application/json" hidden onChange={upload} aria-label="Deck file" />
      {isPublic && <p className="muted">Only for private lobbies. Change who can join to use your own deck.</p>}
      <div role="alert">
        {error && (
          <div className="message">
            <p>{error.message}</p>
            {error.problems.length > 0 && <ul>{error.problems.map((p, i) => <li key={i}>{p}</li>)}</ul>}
          </div>
        )}
      </div>
    </div>
  )
}
