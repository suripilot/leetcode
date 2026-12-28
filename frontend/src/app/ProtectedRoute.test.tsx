import { describe, expect, it } from 'vitest'
import { screen } from '@testing-library/react'
import { Route, Routes, useLocation } from 'react-router'
import { ProtectedRoute } from './ProtectedRoute'
import { AuthStore } from '../auth/authStore'
import { makeAuthApi } from '../test/helpers'
import { renderWithProviders } from '../test/harness'

function LoginSentinel() {
  const location = useLocation()
  const state = location.state as { from?: string } | null
  return <div>Login page reached (from: {state?.from ?? 'none'})</div>
}

function guardRoutes() {
  return (
    <Routes>
      <Route element={<ProtectedRoute />}>
        <Route path="/dashboard" element={<div>Protected content</div>} />
      </Route>
      <Route path="/login" element={<LoginSentinel />} />
    </Routes>
  )
}

describe('ProtectedRoute', () => {
  it('renders children for an authenticated session', async () => {
    const store = new AuthStore(makeAuthApi())
    await store.login({ email: 'ada@example.com', password: 'Password-1234' })

    renderWithProviders(guardRoutes(), store, ['/dashboard'])

    expect(await screen.findByText('Protected content')).toBeInTheDocument()
    expect(screen.queryByText(/Login page reached/)).not.toBeInTheDocument()
  })

  it('redirects anonymous visitors to /login carrying the attempted path', async () => {
    const store = new AuthStore(makeAuthApi())
    await store.hydrate() // no stored token -> anonymous

    renderWithProviders(guardRoutes(), store, ['/dashboard'])

    expect(await screen.findByText(/Login page reached \(from: \/dashboard\)/)).toBeInTheDocument()
    expect(screen.queryByText('Protected content')).not.toBeInTheDocument()
  })

  it('shows a loading state while the session hydrates', () => {
    const store = new AuthStore(makeAuthApi()) // still 'loading'

    renderWithProviders(guardRoutes(), store, ['/dashboard'])

    expect(screen.getByRole('status', { name: 'Loading session' })).toBeInTheDocument()
    expect(screen.queryByText('Protected content')).not.toBeInTheDocument()
    expect(screen.queryByText(/Login page reached/)).not.toBeInTheDocument()
  })
})
