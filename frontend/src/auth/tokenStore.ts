/**
 * Token storage per decision D4: the access token lives in memory only
 * (never persisted), the opaque refresh token lives in localStorage.
 * The API client and the auth store both read/write through this module.
 */
export const REFRESH_TOKEN_STORAGE_KEY = 'leetcode150.refreshToken'

let accessToken: string | null = null

export function getAccessToken(): string | null {
  return accessToken
}

export function setAccessToken(token: string | null): void {
  accessToken = token
}

export function getRefreshToken(): string | null {
  try {
    return window.localStorage.getItem(REFRESH_TOKEN_STORAGE_KEY)
  } catch {
    return null
  }
}

export function setRefreshToken(token: string | null): void {
  try {
    if (token === null) {
      window.localStorage.removeItem(REFRESH_TOKEN_STORAGE_KEY)
    } else {
      window.localStorage.setItem(REFRESH_TOKEN_STORAGE_KEY, token)
    }
  } catch {
    // Storage unavailable (private mode etc.): session simply will not persist.
  }
}

/** Store a freshly issued pair (login / refresh rotation). */
export function setTokens(accessTokenValue: string, refreshTokenValue: string): void {
  setAccessToken(accessTokenValue)
  setRefreshToken(refreshTokenValue)
}

export function clearTokens(): void {
  setAccessToken(null)
  setRefreshToken(null)
}

export function hasRefreshToken(): boolean {
  return getRefreshToken() !== null
}
