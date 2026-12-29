import { useCallback, useEffect, useRef, useState } from 'react'
import type { ClientMessage, LobbyState, Seat } from './types'

const CLOSED_BY_SERVER = 4000 // the server doesn't want us to reconnect
const ERROR_SHOWN_MILLIS = 5000

export interface LobbyConnection {
  state: LobbyState | null
  /** When the turn or the wait after a round runs out, on this browser's performance.now() clock. */
  timerEnds: number | null
  connected: boolean
  error: string | null
  send: (message: ClientMessage) => void
}

/** Keeps a seat connected to its lobby, reconnecting until the server says it's over. */
export function useLobby(seat: Seat, onEnded: (reason: string) => void): LobbyConnection {
  const [latest, setLatest] = useState<{ state: LobbyState; timerEnds: number | null } | null>(null)
  const [connected, setConnected] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const socketRef = useRef<WebSocket | null>(null)
  const onEndedRef = useRef(onEnded)
  onEndedRef.current = onEnded

  useEffect(() => {
    let retry: ReturnType<typeof setTimeout> | undefined
    let failures = 0

    function open() {
      clearTimeout(retry)
      const scheme = location.protocol === 'https:' ? 'wss' : 'ws'
      const socket = new WebSocket(`${scheme}://${location.host}/ws`)
      socketRef.current?.close()
      socketRef.current = socket

      socket.onopen = () => socket.send(JSON.stringify({ type: 'connect', code: seat.code, token: seat.token }))
      socket.onmessage = event => {
        if (socketRef.current !== socket) return
        const message = JSON.parse(event.data)
        if (message.type === 'state') {
          failures = 0
          const state = message as LobbyState
          const left = state.game?.millisLeft ?? null
          setLatest({ state, timerEnds: left === null ? null : performance.now() + left })
          setConnected(true)
        } else {
          setError(message.message)
        }
      }
      socket.onclose = event => {
        if (socketRef.current !== socket) return
        setConnected(false)
        if (event.code === CLOSED_BY_SERVER) {
          onEndedRef.current(event.reason)
        } else {
          retry = setTimeout(open, Math.min(500 * 2 ** failures++, 5000))
        }
      }
    }

    // A browser can take a while to notice that a socket has died, so don't wait for it
    const wentOffline = () => setConnected(false)
    window.addEventListener('offline', wentOffline)
    window.addEventListener('online', open)
    open()
    return () => {
      clearTimeout(retry)
      window.removeEventListener('offline', wentOffline)
      window.removeEventListener('online', open)
      const socket = socketRef.current
      socketRef.current = null
      socket?.close()
    }
  }, [seat.code, seat.token])

  useEffect(() => {
    if (error === null) return
    const timer = setTimeout(() => setError(null), ERROR_SHOWN_MILLIS)
    return () => clearTimeout(timer)
  }, [error])

  const send = useCallback((message: ClientMessage) => {
    if (socketRef.current?.readyState === WebSocket.OPEN) {
      setError(null)
      socketRef.current.send(JSON.stringify(message))
    }
  }, [])

  return { state: latest?.state ?? null, timerEnds: latest?.timerEnds ?? null, connected, error, send }
}
