/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** Optional API base URL override; empty default = same-origin (decision D4). */
  readonly VITE_API_BASE_URL?: string
}
