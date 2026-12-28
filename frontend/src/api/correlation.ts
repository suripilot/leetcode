/**
 * Per-request correlation id (UUID v4). The gateway's CorrelationIdFilter
 * honors an inbound `X-Correlation-Id` and only generates one when absent,
 * so the frontend sends its own on every outbound call (decision D4) —
 * this is the frontend leg of the correlation chain.
 */
export function newCorrelationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  // Defensive fallback for environments without WebCrypto randomUUID.
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (char) => {
    const random = (Math.random() * 16) | 0
    const value = char === 'x' ? random : (random & 0x3) | 0x8
    return value.toString(16)
  })
}
