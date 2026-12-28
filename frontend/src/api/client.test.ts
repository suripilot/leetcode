import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { login, verifyEmail } from './auth'
import { apiRequest, setSessionExpiredHandler } from './client'
import { ApiError } from './errors'
import { clearTokens, getAccessToken, getRefreshToken, setTokens } from '../auth/tokenStore'
import {
  UUID_V4_PATTERN,
  authResponse,
  jsonResponse,
  problemResponse,
  recordCalls,
} from '../test/helpers'

function mockFetch(implementation: (url: string, init?: RequestInit) => Promise<Response>) {
  const fetchMock = vi.fn(implementation)
  Object.defineProperty(globalThis, 'fetch', {
    value: fetchMock,
    configurable: true,
    writable: true,
  })
  return fetchMock
}

describe('api client', () => {
  beforeEach(() => {
    clearTokens()
    setSessionExpiredHandler(null)
  })

  afterEach(() => {
    setSessionExpiredHandler(null)
  })

  it('attaches a fresh UUID v4 X-Correlation-Id to every request', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, { ok: true }))

    await apiRequest('/api/v1/things')
    await apiRequest('/api/v1/things', { method: 'POST', body: { name: 'x' } })

    const recorded = recordCalls(fetchMock)
    expect(recorded).toHaveLength(2)
    const correlationIds = recorded.map((call) => call.headers.get('X-Correlation-Id'))
    for (const id of correlationIds) {
      expect(id).toMatch(UUID_V4_PATTERN)
    }
    expect(correlationIds[0]).not.toEqual(correlationIds[1])
  })

  it('parses RFC 7807 problem+json into a typed ApiError', async () => {
    mockFetch(async () =>
      problemResponse(404, 'Problem Not Found', 'No problem with that slug exists.'),
    )

    const error: unknown = await apiRequest('/api/v1/problems/does-not-exist', {
      allowRefresh: false,
    }).catch((caught: unknown) => caught)

    expect(error).toBeInstanceOf(ApiError)
    const apiError = error as ApiError
    expect(apiError.status).toBe(404)
    expect(apiError.title).toBe('Problem Not Found')
    expect(apiError.detail).toBe('No problem with that slug exists.')
    expect(apiError.type).toBe('about:blank')
    expect(apiError.instance).toBe('/probe/404')
    expect(apiError.userMessage).toBe('No problem with that slug exists.')
  })

  it('falls back to a status-based message when the body is not problem+json', async () => {
    mockFetch(async () => new Response('<html>gateway exploded</html>', { status: 502 }))

    const error: unknown = await apiRequest('/api/v1/things', {
      allowRefresh: false,
    }).catch((caught: unknown) => caught)

    expect(error).toBeInstanceOf(ApiError)
    const apiError = error as ApiError
    expect(apiError.status).toBe(502)
    expect(apiError.userMessage).toContain('502')
  })

  it('refreshes once on 401 and retries the original request with the new pair', async () => {
    setTokens('access-1', 'refresh-1')
    let resourceAttempts = 0
    const fetchMock = mockFetch(async (url: string, init?: RequestInit) => {
      if (url.endsWith('/api/v1/auth/refresh')) {
        return jsonResponse(
          200,
          authResponse({ accessToken: 'access-2', refreshToken: 'refresh-2' }),
        )
      }
      resourceAttempts += 1
      const authorization = (init?.headers as Headers).get('Authorization')
      if (authorization === 'Bearer access-1') {
        return problemResponse(401, 'Unauthorized', 'Access token expired.')
      }
      return jsonResponse(200, { data: 'ok' })
    })

    const result = await apiRequest<{ data: string }>('/api/v1/things')

    expect(result).toEqual({ data: 'ok' })
    expect(resourceAttempts).toBe(2)
    const recorded = recordCalls(fetchMock)
    const refreshCall = recorded.find((call) => call.url.endsWith('/api/v1/auth/refresh'))
    expect(refreshCall).toBeDefined()
    expect(refreshCall?.body).toBe(JSON.stringify({ refreshToken: 'refresh-1' }))
    const retryCall = recorded.filter((call) => call.url.endsWith('/api/v1/things')).at(-1)
    expect((retryCall?.headers as Headers).get('Authorization')).toBe('Bearer access-2')
    // AC5: every request in this set (initial 401, refresh, retry) carries its
    // own fresh UUID v4 X-Correlation-Id.
    for (const call of recorded) {
      expect(call.headers.get('X-Correlation-Id')).toMatch(UUID_V4_PATTERN)
    }
    // Rotation persisted: the new pair replaced the old one in the stores.
    expect(getAccessToken()).toBe('access-2')
    expect(getRefreshToken()).toBe('refresh-2')
  })

  it('clears the session and notifies the handler when refresh fails', async () => {
    setTokens('access-1', 'refresh-1')
    const expiredHandler = vi.fn()
    setSessionExpiredHandler(expiredHandler)
    mockFetch(async (url: string) => {
      if (url.endsWith('/api/v1/auth/refresh')) {
        return problemResponse(401, 'Unauthorized', 'Refresh token is invalid or expired.')
      }
      return problemResponse(401, 'Unauthorized', 'Access token expired.')
    })

    const error: unknown = await apiRequest('/api/v1/things').catch((caught: unknown) => caught)

    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(401)
    expect(expiredHandler).toHaveBeenCalledTimes(1)
    expect(getAccessToken()).toBeNull()
    expect(getRefreshToken()).toBeNull()
  })

  it('shares ONE refresh call across concurrent 401s (no refresh storm)', async () => {
    setTokens('access-1', 'refresh-1')
    let refreshCalls = 0
    const resourceAttempts: string[] = []
    mockFetch(async (url: string, init?: RequestInit) => {
      if (url.endsWith('/api/v1/auth/refresh')) {
        refreshCalls += 1
        return jsonResponse(
          200,
          authResponse({ accessToken: 'access-2', refreshToken: 'refresh-2' }),
        )
      }
      const authorization = (init?.headers as Headers).get('Authorization')
      resourceAttempts.push(url)
      if (authorization === 'Bearer access-1') {
        return problemResponse(401, 'Unauthorized', 'Access token expired.')
      }
      return jsonResponse(200, { url })
    })

    const results = await Promise.all([
      apiRequest<{ url: string }>('/api/v1/one'),
      apiRequest<{ url: string }>('/api/v1/two'),
      apiRequest<{ url: string }>('/api/v1/three'),
    ])

    expect(refreshCalls).toBe(1)
    // Each resource hit exactly twice: initial 401 + one successful retry.
    expect(resourceAttempts).toHaveLength(6)
    expect(results.map((result) => result.url)).toEqual([
      '/api/v1/one',
      '/api/v1/two',
      '/api/v1/three',
    ])
    expect(getAccessToken()).toBe('access-2')
  })

  it('never refreshes for auth-endpoint 401s (bad credentials are domain errors)', async () => {
    setTokens('access-1', 'refresh-1')
    let refreshCalls = 0
    mockFetch(async (url: string) => {
      if (url.endsWith('/api/v1/auth/refresh')) {
        refreshCalls += 1
        return jsonResponse(200, authResponse())
      }
      return problemResponse(401, 'Unauthorized', 'Invalid email or password.')
    })

    const error: unknown = await login({
      email: 'ada@example.com',
      password: 'wrong-password',
    }).catch((caught: unknown) => caught)

    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(401)
    expect(refreshCalls).toBe(0)
    // The failed login must not have touched the stored session.
    expect(getAccessToken()).toBe('access-1')
    expect(getRefreshToken()).toBe('refresh-1')
  })

  it('resolves void on 204 (verify-email)', async () => {
    let capturedUrl = ''
    mockFetch(async (url: string) => {
      capturedUrl = url
      return new Response(null, { status: 204 })
    })

    await expect(verifyEmail('abc123-token')).resolves.toBeUndefined()
    expect(capturedUrl).toBe('/api/v1/auth/verify-email?token=abc123-token')
  })
})
