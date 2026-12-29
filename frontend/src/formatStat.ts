import type { Attribute, Card } from './types'

/** Heights are stored in inches so they can be compared, but shown as feet and inches. */
export function formatStat(card: Card, attribute: Attribute): { value: string; unit: string | null } {
  const stat = card.stats[attribute.id] ?? 0
  if (attribute.unit === 'inches') {
    return { value: `${Math.floor(stat / 12)}'${stat % 12}"`, unit: null }
  }
  return { value: stat.toLocaleString(), unit: attribute.unit }
}
