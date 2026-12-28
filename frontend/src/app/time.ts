/**
 * Display formatting helpers for timestamps (dashboard history rows + the
 * learning-page progress panel). Null-safe: a null timestamp renders an
 * em dash (fresh users have no solvedAt/lastSubmittedAt yet).
 */

export function formatTimestamp(iso: string | null): string {
  if (iso === null) {
    return '—'
  }
  return new Date(iso).toLocaleString()
}

/**
 * Coarse relative time for history rows: "just now" under a minute, then
 * minutes / hours / days; beyond 30 days falls back to the local date.
 */
export function relativeTime(iso: string, now: number = Date.now()): string {
  const elapsedSeconds = Math.max(0, Math.floor((now - new Date(iso).getTime()) / 1000))
  if (elapsedSeconds < 60) {
    return 'just now'
  }
  const minutes = Math.floor(elapsedSeconds / 60)
  if (minutes < 60) {
    return `${String(minutes)} min ago`
  }
  const hours = Math.floor(minutes / 60)
  if (hours < 24) {
    return `${String(hours)} h ago`
  }
  const days = Math.floor(hours / 24)
  if (days < 30) {
    return `${String(days)} d ago`
  }
  return new Date(iso).toLocaleDateString()
}
