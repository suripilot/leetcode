import { clearTokens, getAccessToken, getRefreshToken, setTokens } from '../auth/tokenStore'
import { newCorrelationId } from './correlation'
import { ApiError, toApiError } from './errors'
import type { AuthResponse } from './types'

/**
 * fetch-based API client (decision D4):
 * - relative `/api/v1/**` paths; base URL overridable via VITE_API_BASE_URL
 * - every request carries a fresh `X-Correlation-Id` (UUID v4)
 * - `Authorization: Bearer <accessToken>` injected when a session exists
 * - RFC 7807 problem+json parsed into a typed ApiError
 * - on 401 (outside the auth endpoints) ONE single-flight refresh runs and the
 *   original request retries once; refresh failure clears the session and
 *   notifies the registered handler (the app redirects to /login).
 */
const API_BASE_URL: string = import.meta.env.VITE_API_BASE_URL ?? ''

const AUTH_ENDPOINTS_PREFIX = '/api/v1/auth/'

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

export interface ApiRequestOptions {
  method?: HttpMethod
  /** JSON-serializable request body; omitted for bodyless requests. */
  body?: unknown
  /** Attach the bearer token when an access token exists. Default true. */
  authenticated?: boolean
  /**
   * Allow the single-flight refresh + retry on 401. Default true; the auth
   * endpoints (login/register/verify/refresh) pass false — their 401s are
   * domain errors, not expired sessions.
   */
  allowRefresh?: boolean
}

type SessionExpiredHandler = () => void

let sessionExpiredHandler: SessionExpiredHandler | null = null

/** Wire the callback invoked when a refresh attempt fails (session cleared). */
export function setSessionExpiredHandler(handler: SessionExpiredHandler | null): void {
  sessionExpiredHandler = handler
}

function isAuthEndpoint(path: string): boolean {
  return path.startsWith(AUTH_ENDPOINTS_PREFIX)
}

function buildHeaders(body: unknown, authenticated: boolean): Headers {
  const headers = new Headers({
    Accept: 'application/json',
    'X-Correlation-Id': newCorrelationId(),
  })
  if (body !== undefined) {
    headers.set('Content-Type', 'application/json')
  }
  if (authenticated) {
    const token = getAccessToken()
    if (token !== null) {
      headers.set('Authorization', `Bearer ${token}`)
    }
  }
  return headers
}

function performFetch(path: string, options: ApiRequestOptions): Promise<Response> {
  const { method = 'GET', body, authenticated = true } = options
  return fetch(`${API_BASE_URL}${path}`, {
    method,
    headers: buildHeaders(body, authenticated),
    body: body === undefined ? undefined : JSON.stringify(body),
  })
}

let refreshInFlight: Promise<boolean> | null = null

/** Single-flight guard: concurrent 401s share ONE refresh call (no storm). */
function refreshSingleFlight(): Promise<boolean> {
  if (refreshInFlight === null) {
    const promise = runRefresh().finally(() => {
      refreshInFlight = null
    })
    refreshInFlight = promise
  }
  return refreshInFlight
}

async function runRefresh(): Promise<boolean> {
  const refreshToken = getRefreshToken()
  if (refreshToken === null) {
    return false
  }
  try {
    const response = await fetch(`${API_BASE_URL}/api/v1/auth/refresh`, {
      method: 'POST',
      headers: buildHeaders({ refreshToken }, false),
      body: JSON.stringify({ refreshToken }),
    })
    if (!response.ok) {
      failSession()
      return false
    }
    const auth = (await response.json()) as AuthResponse
    // Rotation: the server revoked the old refresh token with this response.
    setTokens(auth.accessToken, auth.refreshToken)
    return true
  } catch {
    failSession()
    return false
  }
}

function failSession(): void {
  clearTokens()
  sessionExpiredHandler?.()
}

export async function apiRequest<T>(path: string, options: ApiRequestOptions = {}): Promise<T> {
  const { allowRefresh = true } = options
  const response = await performFetch(path, options)
  if (
    response.status === 401 &&
    allowRefresh &&
    !isAuthEndpoint(path) &&
    getRefreshToken() !== null
  ) {
    const refreshed = await refreshSingleFlight()
    if (!refreshed) {
      throw new ApiError({
        status: 401,
        title: 'Session expired',
        detail: 'Your session could not be refreshed. Please sign in again.',
      })
    }
    const retry = await performFetch(path, options)
    return parseResponse<T>(retry)
  }
  return parseResponse<T>(response)
}

async function parseResponse<T>(response: Response): Promise<T> {
  if (response.status === 204) {
    return undefined as T
  }
  if (!response.ok) {
    throw await toApiError(response)
  }
  const text = await response.text()
  if (text.length === 0) {
    return undefined as T
  }
  return JSON.parse(text) as T
}
