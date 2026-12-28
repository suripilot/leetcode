// API DTO shapes — bound to the identity/auth contract verified in the P5
// umbrella audit (docs/briefs/P5-frontend.md § API shapes). Keep in sync with
// the backend records; never widen these with `any`.

export interface RegisterRequest {
  email: string
  displayName: string
  password: string
}

export interface RegisterResponse {
  userId: string
  email: string
}

export interface LoginRequest {
  email: string
  password: string
}

export interface RefreshRequest {
  refreshToken: string
}

/** `AuthResponse` from the identity service (login + refresh share this shape). */
export interface AuthResponse {
  userId: string
  email: string
  displayName: string
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresInSeconds: number
  roles: string[]
}

/** RFC 7807 problem details. Spring sends all five keys; parse defensively. */
export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  instance?: string
}
