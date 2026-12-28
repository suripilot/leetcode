import { describe, expect, it, vi } from 'vitest'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes } from 'react-router'
import { AuthProvider } from '../auth/AuthProvider'
import { AuthStore } from '../auth/authStore'
import DashboardPage from './DashboardPage'
import { jsonResponse, makeAuthApi, problemResponse } from '../test/helpers'
import type {
  PageResponse,
  ProblemProgress,
  ProblemSummary,
  ProgressSummary,
  SubmissionResultResponse,
} from '../api/types'

/**
 * P5-u3b deliverable 2 + AC2: the dashboard replacement. Fetch mock serves
 * the verified server shapes (summary aggregates, per-problem progress, the
 * mode-unfiltered submission history envelope, catalog page). Covered:
 * summary cards (zeros + populated), the slug-resolved Two Sum card,
 * history rows (mode/verdict badges, catalog title mapping, relative time),
 * the empty state, envelope-driven page controls, and error states.
 */

const TWO_SUM_ID = '00000002-0000-4000-8000-00000000002c'
const THREE_SUM_ID = '00000002-0000-4000-8000-00000000001d'

const CATALOG: PageResponse<ProblemSummary> = {
  content: [
    {
      id: TWO_SUM_ID,
      title: 'Two Sum',
      slug: 'two-sum',
      difficulty: 'EASY',
      categoryId: '00000001-0000-4000-8000-000000000005',
      position: 44,
    },
    {
      id: THREE_SUM_ID,
      title: '3Sum',
      slug: '3sum',
      difficulty: 'MEDIUM',
      categoryId: '00000001-0000-4000-8000-000000000002',
      position: 29,
    },
  ],
  page: 0,
  size: 150,
  totalElements: 2,
  totalPages: 1,
}

function summaryFixture(overrides: Partial<ProgressSummary> = {}): ProgressSummary {
  return {
    solvedCount: 0,
    attemptedCount: 0,
    currentStreak: 0,
    longestStreak: 0,
    lastActiveDate: null,
    ...overrides,
  }
}

function progressFixture(overrides: Partial<ProblemProgress> = {}): ProblemProgress {
  return {
    problemId: TWO_SUM_ID,
    status: null,
    attempts: 0,
    acceptedCount: 0,
    solvedAt: null,
    lastSubmittedAt: null,
    bookmarked: false,
    ...overrides,
  }
}

function historyEntry(overrides: Partial<SubmissionResultResponse> = {}): SubmissionResultResponse {
  return {
    submissionId: 'sub-1',
    problemId: TWO_SUM_ID,
    language: 'java',
    mode: 'SUBMIT',
    status: 'COMPLETED',
    verdict: 'ACCEPTED',
    visibleTests: null,
    message: null,
    executionTimeMs: 42,
    createdAt: new Date(Date.now() - 7_320_000).toISOString(),
    completedAt: new Date(Date.now() - 7_318_000).toISOString(),
    ...overrides,
  }
}

function historyPage(
  content: SubmissionResultResponse[],
  overrides: Partial<PageResponse<SubmissionResultResponse>> = {},
): PageResponse<SubmissionResultResponse> {
  return {
    content,
    page: 0,
    size: 20,
    totalElements: content.length,
    totalPages: 1,
    ...overrides,
  }
}

interface DashboardMockOptions {
  summary?: ProgressSummary | Response
  progress?: ProblemProgress
  catalog?: Response
  pages?: PageResponse<SubmissionResultResponse>[]
}

function mockDashboard(options: DashboardMockOptions = {}) {
  return mockFetch(async (url: string) => {
    if (url.startsWith('/api/v1/progress/summary')) {
      return options.summary instanceof Response
        ? options.summary
        : jsonResponse(200, options.summary ?? summaryFixture())
    }
    if (url.startsWith('/api/v1/progress/')) {
      return jsonResponse(200, options.progress ?? progressFixture())
    }
    if (url.startsWith('/api/v1/problems')) {
      return options.catalog ?? jsonResponse(200, CATALOG)
    }
    if (url.startsWith('/api/v1/submissions')) {
      const pageMatch = /(?:\?|&)page=(\d+)/.exec(url)
      const page = pageMatch !== null ? Number(pageMatch[1]) : 0
      const pages = options.pages ?? [historyPage([])]
      return jsonResponse(200, pages[Math.min(page, pages.length - 1)])
    }
    throw new Error(`unexpected URL ${url}`)
  })
}

function mockFetch(implementation: (url: string, init?: RequestInit) => Promise<Response>) {
  const fetchMock = vi.fn(implementation)
  Object.defineProperty(globalThis, 'fetch', {
    value: fetchMock,
    configurable: true,
    writable: true,
  })
  return fetchMock
}

/** Render the dashboard authenticated (Ada / FREE_USER) under a fresh QueryClient. */
async function renderDashboard() {
  const store = new AuthStore(makeAuthApi())
  await store.login({ email: 'ada@example.com', password: 'Password-1234' })
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: 0 } },
  })
  return render(
    <AuthProvider store={store}>
      <QueryClientProvider client={queryClient}>
        <MemoryRouter initialEntries={['/dashboard']}>
          <Routes>
            <Route path="/dashboard" element={<DashboardPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    </AuthProvider>,
  )
}

function region(name: string): HTMLElement {
  return screen.getByRole('region', { name })
}

describe('DashboardPage — summary cards', () => {
  it('keeps the greeting + role chips and renders zeros for a fresh user', async () => {
    mockDashboard()
    await renderDashboard()

    expect(await screen.findByText(/Welcome back, Ada — you are signed in as/)).toBeInTheDocument()
    expect(screen.getByText('FREE_USER')).toBeInTheDocument()

    const summaryRegion = region('Summary')
    expect(within(summaryRegion).getByText('Solved').parentElement).toHaveTextContent('0')
    expect(within(summaryRegion).getByText('Attempted').parentElement).toHaveTextContent('0')
    expect(within(summaryRegion).getByText('Current streak').parentElement).toHaveTextContent('0')
    expect(within(summaryRegion).getByText('Longest streak').parentElement).toHaveTextContent('0')
    expect(within(summaryRegion).getByText('Last active').parentElement).toHaveTextContent(
      'No activity yet',
    )
  })

  it('renders populated counts, streaks and the last-active date', async () => {
    mockDashboard({
      summary: summaryFixture({
        solvedCount: 12,
        attemptedCount: 20,
        currentStreak: 3,
        longestStreak: 7,
        lastActiveDate: '2026-12-26',
      }),
    })
    await renderDashboard()

    // Let the summary query resolve before the synchronous card assertions.
    const summaryRegion = await screen.findByRole('region', { name: 'Summary' })
    await within(summaryRegion).findByText('Solved')
    expect(within(summaryRegion).getByText('Solved').parentElement).toHaveTextContent('12')
    expect(within(summaryRegion).getByText('Attempted').parentElement).toHaveTextContent('20')
    expect(within(summaryRegion).getByText('Current streak').parentElement).toHaveTextContent('3')
    expect(within(summaryRegion).getByText('Longest streak').parentElement).toHaveTextContent('7')
    expect(within(summaryRegion).getByText('Last active').parentElement).toHaveTextContent(
      '2026-12-26',
    )
  })

  it('surfaces a summary error', async () => {
    mockDashboard({ summary: problemResponse(500, 'Server Error', 'progress service unavailable') })
    await renderDashboard()

    expect(await screen.findByLabelText('Progress summary failed to load')).toBeInTheDocument()
  })
})

describe('DashboardPage — Two Sum state card', () => {
  it('resolves the id from the catalog (slug match) and links to /learn/two-sum', async () => {
    mockDashboard({
      progress: progressFixture({
        status: 'SOLVED',
        attempts: 3,
        acceptedCount: 1,
        solvedAt: '2026-12-26T12:00:00Z',
      }),
    })
    await renderDashboard()

    const card = await screen.findByLabelText('Two Sum progress')
    expect(within(card).getByText('Solved')).toBeInTheDocument()
    expect(within(card).getByText('Attempts: 3 · Accepted submissions: 1')).toBeInTheDocument()
    // Locale-dependent timestamp format: assert "digit-led", never the em dash.
    expect(within(card).getByText(/^Solved: \d/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open the workspace' })).toHaveAttribute(
      'href',
      '/learn/two-sum',
    )
  })

  it('renders "Never attempted" for a fresh user', async () => {
    mockDashboard()
    await renderDashboard()

    const card = await screen.findByLabelText('Two Sum progress')
    expect(within(card).getByText('Never attempted')).toBeInTheDocument()
    expect(within(card).getByText('Attempts: 0 · Accepted submissions: 0')).toBeInTheDocument()
    expect(within(card).getByText('Solved: —')).toBeInTheDocument()
  })
})

describe('DashboardPage — submission history', () => {
  it('renders mode + verdict badges, catalog-mapped titles and relative times', async () => {
    mockDashboard({
      pages: [
        historyPage(
          [
            historyEntry({
              submissionId: 'sub-1',
              mode: 'SUBMIT',
              verdict: 'ACCEPTED',
              createdAt: new Date(Date.now() - 7_320_000).toISOString(),
            }),
            historyEntry({
              submissionId: 'sub-2',
              mode: 'RUN',
              verdict: 'WRONG_ANSWER',
              executionTimeMs: 30,
              createdAt: new Date(Date.now() - 150_000).toISOString(),
            }),
            historyEntry({
              submissionId: 'sub-3',
              problemId: THREE_SUM_ID,
              mode: 'SUBMIT',
              status: 'FAILED',
              verdict: null,
              message: 'sandbox infrastructure failure',
              createdAt: new Date(Date.now() - 90_000_000).toISOString(),
            }),
          ],
          { totalElements: 3, totalPages: 1 },
        ),
      ],
    })
    await renderDashboard()

    const historyRegion = region('Submissions')
    const table = await within(historyRegion).findByRole('table', {
      name: 'Submission history',
    })

    // Row 1: SUBMIT + ACCEPTED (green) on Two Sum, relative time.
    expect(within(table).getAllByText('SUBMIT')).toHaveLength(2)
    expect(within(table).getByText('Accepted')).toBeInTheDocument()
    expect(within(table).getByText('2 h ago')).toBeInTheDocument()
    // Row 2: RUN + WRONG_ANSWER (red).
    expect(within(table).getByText('RUN')).toBeInTheDocument()
    expect(within(table).getByText('Wrong Answer')).toBeInTheDocument()
    expect(within(table).getByText('2 min ago')).toBeInTheDocument()
    // Row 3: FAILED = infra state with the message, on the catalog-mapped 3Sum.
    expect(within(table).getByText('Failed')).toBeInTheDocument()
    expect(within(table).getByText('sandbox infrastructure failure')).toBeInTheDocument()
    expect(within(table).getByText('1 d ago')).toBeInTheDocument()

    // Catalog mapping: titles + difficulty chips + learn links.
    expect(within(table).getAllByText('Two Sum')).toHaveLength(2)
    expect(within(table).getByText('3Sum')).toBeInTheDocument()
    expect(within(table).getAllByText('Easy')).toHaveLength(2)
    expect(within(table).getByText('Medium')).toBeInTheDocument()
    const learnLinks = within(table).getAllByRole('link', { name: 'Two Sum' })
    expect(learnLinks).toHaveLength(2)
    for (const link of learnLinks) {
      expect(link).toHaveAttribute('href', '/learn/two-sum')
    }
  })

  it('shows the empty state with a catalog CTA', async () => {
    mockDashboard({ pages: [historyPage([])] })
    await renderDashboard()

    const historyRegion = region('Submissions')
    expect(await within(historyRegion).findByText('No submissions yet.')).toBeInTheDocument()
    expect(within(historyRegion).getByRole('link', { name: 'Browse the catalog' })).toHaveAttribute(
      'href',
      '/problems',
    )
    expect(within(historyRegion).queryByRole('table')).not.toBeInTheDocument()
  })

  it('pages through the envelope: Previous/Next + "Page X of Y · N total"', async () => {
    const user = userEvent.setup()
    const fetchMock = mockDashboard({
      pages: [
        historyPage(
          [
            historyEntry({ submissionId: 'sub-1' }),
            historyEntry({ submissionId: 'sub-2', mode: 'RUN', verdict: 'ACCEPTED' }),
          ],
          { totalElements: 3, totalPages: 2 },
        ),
        historyPage([historyEntry({ submissionId: 'sub-3', verdict: 'WRONG_ANSWER' })], {
          page: 1,
          totalElements: 3,
          totalPages: 2,
        }),
      ],
    })
    await renderDashboard()

    const historyRegion = region('Submissions')
    expect(await within(historyRegion).findByText(/Page 1 of 2 · 3 total/)).toBeInTheDocument()
    expect(within(historyRegion).getByRole('button', { name: 'Previous' })).toBeDisabled()

    await user.click(within(historyRegion).getByRole('button', { name: 'Next' }))
    expect(await within(historyRegion).findByText(/Page 2 of 2 · 3 total/)).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes('page=1'))).toBe(true)
    expect(within(historyRegion).getByRole('button', { name: 'Next' })).toBeDisabled()

    await user.click(within(historyRegion).getByRole('button', { name: 'Previous' }))
    expect(await within(historyRegion).findByText(/Page 1 of 2 · 3 total/)).toBeInTheDocument()
  })

  it('surfaces a history error', async () => {
    mockFetch(async (url: string) => {
      if (url.startsWith('/api/v1/progress/summary')) {
        return jsonResponse(200, summaryFixture())
      }
      if (url.startsWith('/api/v1/progress/')) {
        return jsonResponse(200, progressFixture())
      }
      if (url.startsWith('/api/v1/problems')) {
        return jsonResponse(200, CATALOG)
      }
      if (url.startsWith('/api/v1/submissions')) {
        return problemResponse(500, 'Server Error', 'history unavailable')
      }
      throw new Error(`unexpected URL ${url}`)
    })
    await renderDashboard()

    expect(await screen.findByLabelText('Submission history failed to load')).toBeInTheDocument()
  })
})
