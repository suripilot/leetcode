import { apiRequest } from './client'
import type {
  AuthResponse,
  LoginRequest,
  RefreshRequest,
  RegisterRequest,
  RegisterResponse,
} from './types'

/**
 * Typed endpoint functions for the four auth calls (identity service,
 * gateway-routed under /api/v1/auth). Auth endpoints never trigger the
 * client's refresh interceptor — their 401s are domain errors.
 */

/** POST /api/v1/auth/register -> 201 {userId, email}; sends the verification mail. */
export function registerUser(request: RegisterRequest): Promise<RegisterResponse> {
  return apiRequest<RegisterResponse>('/api/v1/auth/register', {
    method: 'POST',
    body: request,
    authenticated: false,
    allowRefresh: false,
  })
}

/** POST /api/v1/auth/login -> 200 AuthResponse (401 bad creds, 403 unverified, 423 locked). */
export function login(request: LoginRequest): Promise<AuthResponse> {
  return apiRequest<AuthResponse>('/api/v1/auth/login', {
    method: 'POST',
    body: request,
    authenticated: false,
    allowRefresh: false,
  })
}

/** POST /api/v1/auth/refresh -> 200 AuthResponse; the refresh token rotates. */
export function refreshSession(request: RefreshRequest): Promise<AuthResponse> {
  return apiRequest<AuthResponse>('/api/v1/auth/refresh', {
    method: 'POST',
    body: request,
    authenticated: false,
    allowRefresh: false,
  })
}

/** POST /api/v1/auth/verify-email?token=... -> 204 (401 for invalid/expired token). */
export function verifyEmail(token: string): Promise<void> {
  return apiRequest<void>(`/api/v1/auth/verify-email?token=${encodeURIComponent(token)}`, {
    method: 'POST',
    authenticated: false,
    allowRefresh: false,
  })
}
