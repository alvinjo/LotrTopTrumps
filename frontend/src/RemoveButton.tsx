import type { ClientMessage, Player } from './types'

/** For the host only. */
export function RemoveButton({ player, disabled, withName, send }: {
  player: Player
  disabled: boolean
  withName?: boolean
  send: (message: ClientMessage) => void
}) {
  function remove() {
    if (confirm(`Remove ${player.name}? They won't be able to join this lobby again.`)) {
      send({ type: 'kick', playerId: player.id })
    }
  }
  return (
    <button className="remove" disabled={disabled} onClick={remove} aria-label={`Remove ${player.name}`}>
      {withName ? player.name : 'Remove'}
    </button>
  )
}
