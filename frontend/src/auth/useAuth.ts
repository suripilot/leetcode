import { useSyncExternalStore } from 'react'
import { useAuthStore } from './AuthProvider'
import type { AuthState } from './authStore'

/** React binding for the auth store (status + user). */
export function useAuth(): AuthState {
  const store = useAuthStore()
  return useSyncExternalStore(store.subscribe, store.getSnapshot, store.getSnapshot)
}
