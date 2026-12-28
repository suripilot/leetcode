import type { ProblemDetail } from './types'

/**
 * Typed API error parsed from RFC 7807 `application/problem+json` responses.
 * Pages render `userMessage` — never the raw JSON body or a stack trace.
 */
export class ApiError extends Error {
  readonly status: number
  readonly title: string
  readonly detail: string
  readonly type: string
  readonly instance: string | null

  constructor(init: {
    status: number
    title?: string
    detail?: string
    type?: string
    instance?: string | null
    fallback?: string
  }) {
    super(init.detail || init.title || init.fallback || `Request failed with status ${init.status}`)
    this.name = 'ApiError'
    this.status = init.status
    this.title = init.title ?? ''
    this.detail = init.detail ?? ''
    this.type = init.type ?? ''
    this.instance = init.instance ?? null
  }

  /** User-readable message: server `detail`/`title` first, status fallback last. */
  get userMessage(): string {
    if (this.detail) return this.detail
    if (this.title) return this.title
    return STATUS_FALLBACKS[this.status] ?? this.message
  }
}

const STATUS_FALLBACKS: Record<number, string> = {
  400: 'The request was rejected. Please review the highlighted fields.',
  401: 'Your session has expired. Please sign in again.',
  403: 'You do not have permission to perform this action.',
  404: 'The requested resource was not found.',
  409: 'That email is already registered. Try signing in instead.',
  422: 'The request could not be processed. Please review your input.',
  423: 'The account is temporarily locked after repeated failed attempts. Please try again later.',
  503: 'The service is temporarily unavailable. Please try again shortly.',
}

/** Parse an error response body into an ApiError (problem+json when possible). */
export async function toApiError(response: Response): Promise<ApiError> {
  let problem: ProblemDetail | null = null
  try {
    const text = await response.text()
    if (text.length > 0) {
      const parsed: unknown = JSON.parse(text)
      if (isProblemDetail(parsed)) problem = parsed
    }
  } catch {
    problem = null
  }
  return new ApiError({
    status: response.status,
    title: problem?.title,
    detail: problem?.detail,
    type: problem?.type,
    instance: problem?.instance ?? null,
    fallback: `Request failed with status ${response.status} (${response.statusText || 'error'})`,
  })
}

function isProblemDetail(value: unknown): value is ProblemDetail {
  return typeof value === 'object' && value !== null
}
