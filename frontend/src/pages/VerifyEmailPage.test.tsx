import { StrictMode } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import VerifyEmailPage from './VerifyEmailPage'
import { ApiError } from '../api/errors'
import { AuthProvider } from '../auth/AuthProvider'
import { AuthStore } from '../auth/authStore'
import { makeAuthApi } from '../test/helpers'

function renderVerify(
  verifyImpl: (token: string) => Promise<void>,
  initialEntries: string[] = ['/verify-email'],
) {
  const api = makeAuthApi({ verifyEmail: vi.fn(verifyImpl) })
  const store = new AuthStore(api)
  const result = render(
    <StrictMode>
      <AuthProvider store={store}>
        <MemoryRouter initialEntries={initialEntries}>
          <Routes>
            <Route path="/verify-email" element={<VerifyEmailPage />} />
            <Route path="/login" element={<div>Login page reached</div>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </StrictMode>,
  )
  return { api, store, ...result }
}

describe('VerifyEmailPage', () => {
  it('verifies ?token= exactly once under StrictMode and shows the success state', async () => {
    const { api } = renderVerify(
      async () => undefined,
      ['/verify-email?token=abc123-verification-token'],
    )

    expect(await screen.findByText('Email verified')).toBeInTheDocument()
    // Single-use token: the auto attempt must not double-fire under StrictMode.
    expect(api.verifyEmail).toHaveBeenCalledTimes(1)
    expect(api.verifyEmail).toHaveBeenCalledWith('abc123-verification-token')
    expect(screen.getByRole('link', { name: 'Go to log in' })).toHaveAttribute('href', '/login')
  })

  it('shows the error state (and a retry form) for an invalid token', async () => {
    renderVerify(async () => {
      throw new ApiError({
        status: 401,
        title: 'Unauthorized',
        detail: 'Invalid verification token.',
      })
    }, ['/verify-email?token=bad-token'])

    expect(await screen.findByText('Verification failed')).toBeInTheDocument()
    expect(screen.getByText(/invalid or has expired\. Tokens are single-use/)).toBeInTheDocument()
    // The manual form stays available as the retry path.
    expect(screen.getByLabelText('Verification token')).toBeInTheDocument()
  })

  it('verifies a manually pasted token', async () => {
    const user = userEvent.setup()
    const { api } = renderVerify(async () => undefined)

    await user.type(screen.getByLabelText('Verification token'), 'pasted-token-43-chars')
    await user.click(screen.getByRole('button', { name: 'Verify email' }))

    expect(await screen.findByText('Email verified')).toBeInTheDocument()
    expect(api.verifyEmail).toHaveBeenCalledWith('pasted-token-43-chars')
  })

  it('keeps the verify button disabled until a token is entered', () => {
    renderVerify(async () => undefined)

    expect(screen.getByRole('button', { name: 'Verify email' })).toBeDisabled()
  })
})
