import { render, type RenderResult } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import type { ReactElement } from 'react'
import { AuthProvider } from '../auth/AuthProvider'
import type { AuthStore } from '../auth/authStore'

/**
 * Render a page under test with an injected AuthStore + MemoryRouter.
 * `ui` is typically a <Routes> tree so navigation assertions work.
 */
export function renderWithProviders(
  ui: ReactElement,
  store: AuthStore,
  initialEntries: string[] = ['/'],
): RenderResult {
  return render(
    <AuthProvider store={store}>
      <MemoryRouter initialEntries={initialEntries}>{ui}</MemoryRouter>
    </AuthProvider>,
  )
}
