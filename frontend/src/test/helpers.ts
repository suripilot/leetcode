import { vi } from 'vitest'
import type { AuthApi } from '../auth/authStore'
import type { AuthResponse } from '../api/types'

/** UUID v4 shape (the correlation-id contract from decision D4). */
export const UUID_V4_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i

export interface RecordedCall {
  url: string
  method: string
  headers: Headers
  body: RequestInit['body']
}

/** Normalize vi.fn fetch calls into url/method/headers/body triples. */
export function recordCalls(mock: { mock: { calls: unknown[][] } }): RecordedCall[] {
  return mock.mock.calls.map((call) => {
    const [url, init] = call as [string, RequestInit | undefined]
    return {
      url,
      method: init?.method ?? 'GET',
      headers: init?.headers as Headers,
      body: init?.body,
    }
  })
}

export function jsonResponse(status: number, body: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

export function problemResponse(
  status: number,
  title: string,
  detail: string,
  type = 'about:blank',
): Response {
  return jsonResponse(status, {
    type,
    title,
    status,
    detail,
    instance: `/probe/${status}`,
  })
}

export function authResponse(overrides: Partial<AuthResponse> = {}): AuthResponse {
  return {
    userId: '11111111-1111-4111-8111-111111111111',
    email: 'ada@example.com',
    displayName: 'Ada',
    accessToken: 'access-1',
    refreshToken: 'refresh-1',
    tokenType: 'Bearer',
    expiresInSeconds: 900,
    roles: ['FREE_USER'],
    ...overrides,
  }
}

/** Fake AuthApi surface for store/page tests (constructor-injected store). */
export function makeAuthApi(overrides: Partial<AuthApi> = {}): AuthApi {
  return {
    login: vi.fn(async () => authResponse()),
    registerUser: vi.fn(async () => ({
      userId: '11111111-1111-4111-8111-111111111111',
      email: 'ada@example.com',
    })),
    verifyEmail: vi.fn(async () => undefined),
    refreshSession: vi.fn(async () =>
      authResponse({ accessToken: 'access-2', refreshToken: 'refresh-2' }),
    ),
    ...overrides,
  }
}
