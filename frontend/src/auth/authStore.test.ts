import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/errors'
import { AuthStore, type AuthApi } from './authStore'
import {
  REFRESH_TOKEN_STORAGE_KEY,
  clearTokens,
  getAccessToken,
  getRefreshToken,
  setRefreshToken,
  setTokens,
} from './tokenStore'
import { authResponse } from '../test/helpers'

function makeApi(overrides: Partial<AuthApi> = {}): AuthApi {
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

describe('AuthStore', () => {
  beforeEach(() => {
    clearTokens()
  })

  it('login stores the session and both tokens', async () => {
    const api = makeApi()
    const store = new AuthStore(api)

    const user = await store.login({ email: 'ada@example.com', password: 'Password-1234' })

    expect(user).toEqual({
      userId: '11111111-1111-4111-8111-111111111111',
      email: 'ada@example.com',
      displayName: 'Ada',
      roles: ['FREE_USER'],
    })
    expect(store.getSnapshot().status).toBe('authenticated')
    expect(getAccessToken()).toBe('access-1')
    expect(getRefreshToken()).toBe('refresh-1')
  })

  it('login failure keeps the session anonymous and propagates the ApiError', async () => {
    const api = makeApi({
      login: vi.fn(async () => {
        throw new ApiError({ status: 403, title: 'Email not verified' })
      }),
    })
    const store = new AuthStore(api)
    await store.hydrate() // no stored token -> anonymous

    const error: unknown = await store
      .login({ email: 'ada@example.com', password: 'Password-1234' })
      .catch((caught: unknown) => caught)

    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(403)
    expect(store.getSnapshot().status).toBe('anonymous')
    expect(getAccessToken()).toBeNull()
  })

  it('refresh exchanges the stored token and persists the rotated pair', async () => {
    const api = makeApi()
    const store = new AuthStore(api)
    setTokens('access-1', 'refresh-1')

    const user = await store.refresh()

    expect(api.refreshSession).toHaveBeenCalledWith({ refreshToken: 'refresh-1' })
    expect(user.displayName).toBe('Ada')
    expect(store.getSnapshot().status).toBe('authenticated')
    expect(getAccessToken()).toBe('access-2')
    expect(getRefreshToken()).toBe('refresh-2')
  })

  it('refresh failure clears tokens and degrades to anonymous', async () => {
    const api = makeApi({
      refreshSession: vi.fn(async () => {
        throw new ApiError({ status: 401, title: 'Unauthorized', detail: 'Refresh token revoked.' })
      }),
    })
    const store = new AuthStore(api)
    setTokens('access-1', 'refresh-1')

    const error: unknown = await store.refresh().catch((caught: unknown) => caught)

    expect(error).toBeInstanceOf(ApiError)
    expect(getAccessToken()).toBeNull()
    expect(getRefreshToken()).toBeNull()
    expect(store.getSnapshot()).toEqual({ status: 'anonymous', user: null })
  })

  it('logout clears session state and both tokens', async () => {
    const store = new AuthStore(makeApi())
    await store.login({ email: 'ada@example.com', password: 'Password-1234' })

    store.logout()

    expect(store.getSnapshot()).toEqual({ status: 'anonymous', user: null })
    expect(getAccessToken()).toBeNull()
    expect(getRefreshToken()).toBeNull()
  })

  it('handleSessionExpired clears everything (wired to the API client)', async () => {
    const store = new AuthStore(makeApi())
    await store.login({ email: 'ada@example.com', password: 'Password-1234' })

    store.handleSessionExpired()

    expect(store.getSnapshot()).toEqual({ status: 'anonymous', user: null })
    expect(getAccessToken()).toBeNull()
    expect(getRefreshToken()).toBeNull()
  })

  it('hydrate restores the session from the stored refresh token', async () => {
    const api = makeApi()
    const store = new AuthStore(api)
    setRefreshToken('refresh-1')

    await store.hydrate()

    expect(api.refreshSession).toHaveBeenCalledWith({ refreshToken: 'refresh-1' })
    expect(store.getSnapshot().status).toBe('authenticated')
    expect(store.getSnapshot().user?.email).toBe('ada@example.com')
    // Hydration rotates the pair too.
    expect(getAccessToken()).toBe('access-2')
    expect(getRefreshToken()).toBe('refresh-2')
  })

  it('hydrate without a stored token goes straight to anonymous (no API call)', async () => {
    const api = makeApi()
    const store = new AuthStore(api)

    await store.hydrate()

    expect(api.refreshSession).not.toHaveBeenCalled()
    expect(store.getSnapshot()).toEqual({ status: 'anonymous', user: null })
  })

  it('hydrate failure clears tokens and degrades to anonymous', async () => {
    const api = makeApi({
      refreshSession: vi.fn(async () => {
        throw new ApiError({ status: 401, title: 'Unauthorized', detail: 'Refresh token revoked.' })
      }),
    })
    const store = new AuthStore(api)
    setTokens('access-1', 'refresh-1')

    await store.hydrate()

    expect(store.getSnapshot()).toEqual({ status: 'anonymous', user: null })
    expect(getAccessToken()).toBeNull()
    expect(getRefreshToken()).toBeNull()
    expect(window.localStorage.getItem(REFRESH_TOKEN_STORAGE_KEY)).toBeNull()
  })

  it('hydrate is one-shot even when invoked twice (StrictMode safety)', async () => {
    const api = makeApi()
    const store = new AuthStore(api)
    setRefreshToken('refresh-1')

    await Promise.all([store.hydrate(), store.hydrate()])

    // A second refresh with the pre-rotation token would revoke the family.
    expect(api.refreshSession).toHaveBeenCalledTimes(1)
    expect(store.getSnapshot().status).toBe('authenticated')
  })

  it('register and verifyEmail delegate to the API', async () => {
    const api = makeApi()
    const store = new AuthStore(api)

    const registered = await store.register({
      email: 'ada@example.com',
      displayName: 'Ada',
      password: 'Password-1234',
    })
    await store.verifyEmail('token-abc')

    expect(registered.email).toBe('ada@example.com')
    expect(api.registerUser).toHaveBeenCalledWith({
      email: 'ada@example.com',
      displayName: 'Ada',
      password: 'Password-1234',
    })
    expect(api.verifyEmail).toHaveBeenCalledWith('token-abc')
  })
})
