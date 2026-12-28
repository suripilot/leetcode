import * as authApi from '../api/auth'
import { ApiError } from '../api/errors'
import type {
  AuthResponse,
  LoginRequest,
  RefreshRequest,
  RegisterRequest,
  RegisterResponse,
} from '../api/types'
import { clearTokens, getRefreshToken, setTokens } from './tokenStore'

export type AuthStatus = 'loading' | 'anonymous' | 'authenticated'

export interface AuthUser {
  userId: string
  email: string
  displayName: string
  roles: string[]
}

export interface AuthState {
  status: AuthStatus
  user: AuthUser | null
}

/** Injectable auth surface — unit tests construct the store with a fake. */
export interface AuthApi {
  login(request: LoginRequest): Promise<AuthResponse>
  registerUser(request: RegisterRequest): Promise<RegisterResponse>
  verifyEmail(token: string): Promise<void>
  refreshSession(request: RefreshRequest): Promise<AuthResponse>
}

const realAuthApi: AuthApi = {
  login: authApi.login,
  registerUser: authApi.registerUser,
  verifyEmail: authApi.verifyEmail,
  refreshSession: authApi.refreshSession,
}

/**
 * Session state per decisions D4/D5: access token in memory (tokenStore),
 * refresh token in localStorage, user profile in React-visible state.
 * Plain subscribe/notify store so `useAuth` works via useSyncExternalStore
 * and the store stays unit-testable without rendering.
 */
export class AuthStore {
  private state: AuthState = { status: 'loading', user: null }
  private readonly api: AuthApi
  private readonly listeners = new Set<() => void>()
  private hydrationStarted = false

  constructor(api: AuthApi = realAuthApi) {
    this.api = api
  }

  getSnapshot = (): AuthState => this.state

  subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener)
    return () => {
      this.listeners.delete(listener)
    }
  }

  private setState(next: AuthState): void {
    this.state = next
    for (const listener of this.listeners) {
      listener()
    }
  }

  /**
   * Restore the session on app load: one refresh call against the stored
   * refresh token (the access token is memory-only and never persisted).
   * Any failure degrades to anonymous — the user simply signs in again.
   */
  async hydrate(): Promise<void> {
    // One-shot: StrictMode double-effect (or any re-entry) must never fire a
    // second refresh with the pre-rotation token — that would count as reuse
    // of a rotated token and revoke the whole family.
    if (this.hydrationStarted) {
      return
    }
    this.hydrationStarted = true
    if (getRefreshToken() === null) {
      this.setState({ status: 'anonymous', user: null })
      return
    }
    try {
      await this.refresh()
    } catch {
      // refresh() already cleared tokens and degraded to anonymous.
    }
  }

  /**
   * Exchange the stored (rotating) refresh token for a fresh pair. On failure
   * the session is cleared and the error rethrown for the caller to surface.
   */
  async refresh(): Promise<AuthUser> {
    const refreshToken = getRefreshToken()
    if (refreshToken === null) {
      throw new ApiError({
        status: 401,
        title: 'No session',
        detail: 'No stored refresh token to refresh from.',
      })
    }
    try {
      const auth = await this.api.refreshSession({ refreshToken })
      return this.applySession(auth)
    } catch (error) {
      clearTokens()
      this.setState({ status: 'anonymous', user: null })
      throw error
    }
  }

  async login(request: LoginRequest): Promise<AuthUser> {
    const auth = await this.api.login(request)
    return this.applySession(auth)
  }

  async register(request: RegisterRequest): Promise<RegisterResponse> {
    return this.api.registerUser(request)
  }

  async verifyEmail(token: string): Promise<void> {
    await this.api.verifyEmail(token)
  }

  logout(): void {
    clearTokens()
    this.setState({ status: 'anonymous', user: null })
  }

  /** Wired to the API client: a failed refresh means the session is gone. */
  handleSessionExpired(): void {
    clearTokens()
    this.setState({ status: 'anonymous', user: null })
  }

  private applySession(auth: AuthResponse): AuthUser {
    setTokens(auth.accessToken, auth.refreshToken)
    const user: AuthUser = {
      userId: auth.userId,
      email: auth.email,
      displayName: auth.displayName,
      roles: auth.roles,
    }
    this.setState({ status: 'authenticated', user })
    return user
  }
}

/** App-level singleton wired with the real API client. */
export const authStore = new AuthStore()
