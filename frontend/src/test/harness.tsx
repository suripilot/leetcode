import { render, type RenderResult } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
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

/**
 * Render with a FRESH QueryClient (retry off, no stale cache) + MemoryRouter —
 * for pages consuming TanStack Query hooks (P5 unit 2 catalog/learning pages,
 * which do not consume auth state). Each call gets its own client, so tests
 * never share query cache between cases.
 */
export function renderWithQuery(ui: ReactElement, initialEntries: string[] = ['/']): RenderResult {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={initialEntries}>{ui}</MemoryRouter>
    </QueryClientProvider>,
  )
}
