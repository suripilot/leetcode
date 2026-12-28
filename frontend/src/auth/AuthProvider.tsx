import { createContext, useContext, type ReactNode } from 'react'
import { AuthStore } from './authStore'

const AuthStoreContext = createContext<AuthStore | null>(null)

export function AuthProvider({ store, children }: { store: AuthStore; children: ReactNode }) {
  return <AuthStoreContext.Provider value={store}>{children}</AuthStoreContext.Provider>
}

export function useAuthStore(): AuthStore {
  const store = useContext(AuthStoreContext)
  if (store === null) {
    throw new Error('useAuthStore must be used within an AuthProvider')
  }
  return store
}
