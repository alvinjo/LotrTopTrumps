import { useCallback, useState } from 'react'
import { Home } from './Home'
import { Room } from './Room'
import type { Seat } from './types'

// Session storage is per tab, so a refresh keeps your seat but a new tab can be another player
const SEAT_KEY = 'seat'

function codeFromUrl(): string | null {
  return location.pathname.match(/^\/join\/([^/]+)$/)?.[1]?.toUpperCase() ?? null
}

/** Ignored if the tab has since been sent to a different lobby. */
function savedSeat(): Seat | null {
  const saved = sessionStorage.getItem(SEAT_KEY)
  if (!saved) return null
  const seat = JSON.parse(saved) as Seat
  const code = codeFromUrl()
  return code === null || code === seat.code ? seat : null
}

export function App() {
  const [seat, setSeat] = useState(savedSeat)
  const [inviteCode, setInviteCode] = useState(codeFromUrl)
  const [notice, setNotice] = useState<string | null>(null)

  function sitDown(newSeat: Seat) {
    sessionStorage.setItem(SEAT_KEY, JSON.stringify(newSeat))
    history.replaceState(null, '', `/join/${newSeat.code}`)
    setNotice(null)
    setSeat(newSeat)
  }

  const goHome = useCallback(() => {
    history.replaceState(null, '', '/')
    setInviteCode(null)
  }, [])

  const onEnded = useCallback((reason: string) => {
    sessionStorage.removeItem(SEAT_KEY)
    setSeat(null)
    setNotice(reason === 'You left the lobby' ? null : reason)
    goHome()
  }, [goHome])

  return seat
    ? <Room key={seat.token} seat={seat} onEnded={onEnded} />
    : <Home inviteCode={inviteCode} notice={notice} onSeat={sitDown} onCancelInvite={goHome} />
}
