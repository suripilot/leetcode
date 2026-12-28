import { describe, expect, it, vi } from 'vitest'
import { fireEvent, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import RegisterPage from './RegisterPage'
import { ApiError } from '../api/errors'
import { AuthStore } from '../auth/authStore'
import type { RegisterRequest, RegisterResponse } from '../api/types'
import { makeAuthApi } from '../test/helpers'
import { renderWithProviders } from '../test/harness'

function renderRegister(registerImpl: (request: RegisterRequest) => Promise<RegisterResponse>) {
  const api = makeAuthApi({ registerUser: vi.fn(registerImpl) })
  const store = new AuthStore(api)
  const result = renderWithProviders(
    <Routes>
      <Route path="/register" element={<RegisterPage />} />
      <Route path="/login" element={<div>Login page reached</div>} />
      <Route path="/verify-email" element={<div>Verify page reached</div>} />
    </Routes>,
    store,
    ['/register'],
  )
  return { api, store, ...result }
}

const VALID = {
  email: 'ada@example.com',
  displayName: 'Ada Lovelace',
  password: 'Password-1234',
}

async function fillValidForm(user: ReturnType<typeof userEvent.setup>): Promise<void> {
  await user.type(screen.getByLabelText('Email'), VALID.email)
  await user.type(screen.getByLabelText('Display name'), VALID.displayName)
  await user.type(screen.getByLabelText('Password'), VALID.password)
}

describe('RegisterPage', () => {
  it('shows the check-your-email state after 201', async () => {
    const user = userEvent.setup()
    const { api } = renderRegister(async () => ({
      userId: '11111111-1111-4111-8111-111111111111',
      email: VALID.email,
    }))

    await fillValidForm(user)
    await user.click(screen.getByRole('button', { name: /create account/i }))

    expect(await screen.findByText('Check your email')).toBeInTheDocument()
    expect(screen.getByText(/We sent a verification token to/)).toBeInTheDocument()
    expect(screen.getByText('ada@example.com')).toBeInTheDocument()
    expect(screen.getByText(/MailHog/)).toBeInTheDocument()
    const verifyLink = screen.getByRole('link', { name: /I have the token/i })
    expect(verifyLink).toHaveAttribute('href', '/verify-email')
    expect(api.registerUser).toHaveBeenCalledWith({
      email: VALID.email,
      displayName: VALID.displayName,
      password: VALID.password,
    })
  })

  it('mirrors the server bounds: email > 320, displayName > 120, password < 10', async () => {
    const user = userEvent.setup()
    const { api } = renderRegister(async () => {
      throw new Error('must not be called')
    })

    fireEvent.change(screen.getByLabelText('Email'), {
      target: { value: `${'a'.repeat(316)}@example.com` }, // 328 chars
    })
    fireEvent.change(screen.getByLabelText('Display name'), {
      target: { value: 'x'.repeat(121) },
    })
    fireEvent.change(screen.getByLabelText('Password'), {
      target: { value: 'short' },
    })
    await user.click(screen.getByRole('button', { name: /create account/i }))

    expect(await screen.findByText('Email must be at most 320 characters.')).toBeInTheDocument()
    expect(
      screen.getByText('Display name must be between 1 and 120 characters.'),
    ).toBeInTheDocument()
    expect(screen.getByText('Password must be between 10 and 128 characters.')).toBeInTheDocument()
    expect(api.registerUser).not.toHaveBeenCalled()
  })

  it('requires a display name and a well-formed email', async () => {
    const user = userEvent.setup()
    const { api } = renderRegister(async () => {
      throw new Error('must not be called')
    })

    await user.type(screen.getByLabelText('Email'), 'not-an-email')
    await user.click(screen.getByRole('button', { name: /create account/i }))

    expect(await screen.findByText('Enter a valid email address.')).toBeInTheDocument()
    expect(screen.getByText('Display name is required.')).toBeInTheDocument()
    expect(screen.getByText('Password must be between 10 and 128 characters.')).toBeInTheDocument()
    expect(api.registerUser).not.toHaveBeenCalled()
  })

  it('maps 409 to the email-taken alert with a sign-in link', async () => {
    const user = userEvent.setup()
    renderRegister(async () => {
      throw new ApiError({
        status: 409,
        title: 'Conflict',
        detail: 'Email is already registered.',
      })
    })

    await fillValidForm(user)
    await user.click(screen.getByRole('button', { name: /create account/i }))

    expect(await screen.findByText('Email already registered')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Try signing in instead/ })).toHaveAttribute(
      'href',
      '/login',
    )
  })

  it('surfaces other API failures as readable messages', async () => {
    const user = userEvent.setup()
    renderRegister(async () => {
      throw new ApiError({
        status: 503,
        title: 'Service Unavailable',
        detail: 'Identity service is starting up.',
      })
    })

    await fillValidForm(user)
    await user.click(screen.getByRole('button', { name: /create account/i }))

    expect(await screen.findByText('Registration failed')).toBeInTheDocument()
    expect(screen.getByText('Identity service is starting up.')).toBeInTheDocument()
  })
})
