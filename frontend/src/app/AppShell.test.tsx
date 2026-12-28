import { describe, expect, it } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { AppShell } from './AppShell'
import { AuthStore } from '../auth/authStore'
import { getAccessToken, getRefreshToken } from '../auth/tokenStore'
import { makeAuthApi } from '../test/helpers'
import { renderWithProviders } from '../test/harness'

function shellRoutes() {
  return (
    <Routes>
      <Route element={<AppShell />}>
        <Route path="/dashboard" element={<div>Protected content</div>} />
        <Route path="/login" element={<div>Login page reached</div>} />
      </Route>
    </Routes>
  )
}

describe('AppShell', () => {
  it('shows auth-aware navigation for anonymous and authenticated sessions', async () => {
    const anonymousStore = new AuthStore(makeAuthApi())
    await anonymousStore.hydrate()
    const { unmount } = renderWithProviders(shellRoutes(), anonymousStore, ['/dashboard'])
    expect(screen.getByRole('link', { name: 'Log in' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Sign up' })).toBeInTheDocument()
    unmount()

    const authedStore = new AuthStore(makeAuthApi())
    await authedStore.login({ email: 'ada@example.com', password: 'Password-1234' })
    renderWithProviders(shellRoutes(), authedStore, ['/dashboard'])
    expect(screen.getByRole('link', { name: 'Dashboard' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Log out' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Sign up' })).not.toBeInTheDocument()
  })

  it('logout clears the session and navigates to /login', async () => {
    const user = userEvent.setup()
    const store = new AuthStore(makeAuthApi())
    await store.login({ email: 'ada@example.com', password: 'Password-1234' })

    renderWithProviders(shellRoutes(), store, ['/dashboard'])
    expect(screen.getByText('Protected content')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Log out' }))

    expect(await screen.findByText('Login page reached')).toBeInTheDocument()
    expect(store.getSnapshot().status).toBe('anonymous')
    expect(store.getSnapshot().user).toBeNull()
    expect(getAccessToken()).toBeNull()
    expect(getRefreshToken()).toBeNull()
  })
})
