import { describe, expect, it, vi } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import LoginPage from './LoginPage'
import { ApiError } from '../api/errors'
import { AuthStore } from '../auth/authStore'
import type { AuthResponse, LoginRequest } from '../api/types'
import { authResponse, makeAuthApi } from '../test/helpers'
import { renderWithProviders } from '../test/harness'

function renderLogin(loginImpl: (request: LoginRequest) => Promise<AuthResponse>) {
  const api = makeAuthApi({ login: vi.fn(loginImpl) })
  const store = new AuthStore(api)
  const result = renderWithProviders(
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/dashboard" element={<div>Dashboard reached</div>} />
    </Routes>,
    store,
    ['/login'],
  )
  return { api, store, ...result }
}

async function fillCredentials(user: ReturnType<typeof userEvent.setup>): Promise<void> {
  await user.type(screen.getByLabelText('Email'), 'ada@example.com')
  await user.type(screen.getByLabelText('Password'), 'Password-1234')
}

describe('LoginPage', () => {
  it('navigates to the dashboard after a successful login', async () => {
    const user = userEvent.setup()
    const { api, store } = renderLogin(async () => authResponse())

    await fillCredentials(user)
    await user.click(screen.getByRole('button', { name: /sign in/i }))

    expect(await screen.findByText('Dashboard reached')).toBeInTheDocument()
    expect(api.login).toHaveBeenCalledWith({
      email: 'ada@example.com',
      password: 'Password-1234',
    })
    expect(store.getSnapshot().status).toBe('authenticated')
  })

  it('maps 401 to the invalid-credentials message', async () => {
    const user = userEvent.setup()
    renderLogin(async () => {
      throw new ApiError({
        status: 401,
        title: 'Unauthorized',
        detail: 'Invalid email or password.',
      })
    })

    await fillCredentials(user)
    await user.click(screen.getByRole('button', { name: /sign in/i }))

    expect(await screen.findByText('Invalid credentials')).toBeInTheDocument()
    expect(
      screen.getByText(/Invalid email or password\. Please check your credentials/),
    ).toBeInTheDocument()
    expect(screen.queryByText('Email not verified')).not.toBeInTheDocument()
  })

  it('maps 403 to the email-not-verified message with a verify CTA', async () => {
    const user = userEvent.setup()
    renderLogin(async () => {
      throw new ApiError({
        status: 403,
        title: 'Email not verified',
        detail: 'Please verify your email address before signing in.',
      })
    })

    await fillCredentials(user)
    await user.click(screen.getByRole('button', { name: /sign in/i }))

    expect(await screen.findByText('Email not verified')).toBeInTheDocument()
    const verifyLink = await screen.findByRole('link', { name: 'Verify email' })
    expect(verifyLink).toHaveAttribute('href', '/verify-email')
    expect(screen.getByText(/MailHog at http:\/\/localhost:8025/)).toBeInTheDocument()
  })

  it('maps 423 to the account-locked message', async () => {
    const user = userEvent.setup()
    renderLogin(async () => {
      throw new ApiError({
        status: 423,
        title: 'Account locked',
        detail: 'Account locked due to too many failed attempts.',
      })
    })

    await fillCredentials(user)
    await user.click(screen.getByRole('button', { name: /sign in/i }))

    expect(await screen.findByText('Account locked')).toBeInTheDocument()
    expect(screen.getByText(/locked for 15 minutes/)).toBeInTheDocument()
  })

  it('blocks submission and shows required-field errors on an empty form', async () => {
    const user = userEvent.setup()
    const { api } = renderLogin(async () => {
      throw new Error('must not be called')
    })

    await user.click(screen.getByRole('button', { name: /sign in/i }))

    expect(await screen.findByText('Email is required.')).toBeInTheDocument()
    expect(screen.getByText('Password is required.')).toBeInTheDocument()
    expect(api.login).not.toHaveBeenCalled()
  })

  it('rejects a malformed email before hitting the API', async () => {
    const user = userEvent.setup()
    const { api } = renderLogin(async () => {
      throw new Error('must not be called')
    })

    await user.type(screen.getByLabelText('Email'), 'not-an-email')
    await user.type(screen.getByLabelText('Password'), 'Password-1234')
    await user.click(screen.getByRole('button', { name: /sign in/i }))

    expect(await screen.findByText('Enter a valid email address.')).toBeInTheDocument()
    expect(api.login).not.toHaveBeenCalled()
  })
})
