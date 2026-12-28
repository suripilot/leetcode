import { describe, expect, it, vi } from 'vitest'
import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import ProblemsPage from './ProblemsPage'
import type { Category, PageResponse, ProblemSummary } from '../api/types'
import { jsonResponse, problemResponse, recordCalls } from '../test/helpers'
import { renderWithQuery } from '../test/harness'

/**
 * Roadmap page (P5-u2 deliverable 3): categories with counts, difficulty
 * filter + pagination driving the request params, problem rows (position,
 * title, color-coded difficulty chip, link to /learn/:slug), and the
 * empty/error states.
 */

function mockFetch(implementation: (url: string, init?: RequestInit) => Promise<Response>) {
  const fetchMock = vi.fn(implementation)
  Object.defineProperty(globalThis, 'fetch', {
    value: fetchMock,
    configurable: true,
    writable: true,
  })
  return fetchMock
}

const CATEGORY_FIXTURE: Category[] = [
  {
    id: '00000001-0000-4000-8000-000000000001',
    name: 'Array / String',
    slug: 'array-string',
    position: 1,
    problemCount: 24,
  },
  {
    id: '00000001-0000-4000-8000-000000000002',
    name: 'Two Pointers',
    slug: 'two-pointers',
    position: 2,
    problemCount: 5,
  },
]

const PROBLEM_ROWS: ProblemSummary[] = [
  {
    id: '00000002-0000-4000-8000-000000000001',
    title: 'Merge Sorted Array',
    slug: 'merge-sorted-array',
    difficulty: 'EASY',
    categoryId: '00000001-0000-4000-8000-000000000001',
    position: 1,
  },
  {
    id: '00000002-0000-4000-8000-00000000002c',
    title: 'Two Sum',
    slug: 'two-sum',
    difficulty: 'EASY',
    categoryId: '00000001-0000-4000-8000-000000000005',
    position: 44,
  },
]

interface CatalogMockOptions {
  /** Envelope for /api/v1/problems; a Response short-circuits (error states). */
  problems?: PageResponse<ProblemSummary> | Response
  /** Echo the requested page into the envelope (pagination assertions). */
  echoPage?: boolean
}

function mockCatalogFetch(options: CatalogMockOptions = {}) {
  return mockFetch(async (url: string) => {
    if (url.startsWith('/api/v1/categories')) {
      return jsonResponse(200, CATEGORY_FIXTURE)
    }
    if (url.startsWith('/api/v1/problems')) {
      const problems = options.problems
      if (problems instanceof Response) {
        return problems
      }
      if (options.echoPage) {
        const params = new URL(url, 'http://localhost').searchParams
        const page = Number(params.get('page') ?? '0')
        return jsonResponse(200, {
          content: PROBLEM_ROWS,
          page,
          size: 50,
          totalElements: 150,
          totalPages: 3,
        })
      }
      return jsonResponse(
        200,
        problems ?? {
          content: PROBLEM_ROWS,
          page: 0,
          size: 50,
          totalElements: PROBLEM_ROWS.length,
          totalPages: 1,
        },
      )
    }
    throw new Error(`unexpected URL ${url}`)
  })
}

function renderProblems() {
  return renderWithQuery(
    <Routes>
      <Route path="/problems" element={<ProblemsPage />} />
    </Routes>,
    ['/problems'],
  )
}

function problemsUrls(fetchMock: { mock: { calls: unknown[][] } }): string[] {
  return recordCalls(fetchMock)
    .map((call) => call.url)
    .filter((url) => url.startsWith('/api/v1/problems'))
}

describe('ProblemsPage', () => {
  it('renders category chips with counts and problem rows', async () => {
    mockCatalogFetch()
    renderProblems()

    expect(await screen.findByText('Array / String (24)')).toBeInTheDocument()
    expect(screen.getByText('Two Pointers (5)')).toBeInTheDocument()
    expect(screen.getByText('All categories')).toBeInTheDocument()

    expect(await screen.findByText('Two Sum')).toBeInTheDocument()
    expect(screen.getByText('#44')).toBeInTheDocument()
    expect(screen.getByText('Merge Sorted Array')).toBeInTheDocument()
    expect(screen.getAllByText('Easy').length).toBeGreaterThanOrEqual(2)
    expect(screen.getByText('2 problems')).toBeInTheDocument()

    const link = screen.getByRole('link', { name: 'Two Sum' })
    expect(link).toHaveAttribute('href', '/learn/two-sum')
  })

  it('difficulty filter drives the request params', async () => {
    const fetchMock = mockCatalogFetch()
    const user = userEvent.setup()
    renderProblems()
    await screen.findByText('Two Sum')
    expect(problemsUrls(fetchMock).at(-1)).toBe('/api/v1/problems?page=0&size=50')

    const group = screen.getByRole('group', { name: 'Difficulty filter' })
    await user.click(within(group).getByRole('button', { name: 'Medium' }))

    await waitFor(() =>
      expect(problemsUrls(fetchMock).at(-1)).toBe(
        '/api/v1/problems?difficulty=MEDIUM&page=0&size=50',
      ),
    )
  })

  it('category chips drive the categorySlug param and reset to page 0', async () => {
    const fetchMock = mockCatalogFetch({ echoPage: true })
    const user = userEvent.setup()
    renderProblems()
    await screen.findByText('Two Sum')

    // Move to page 1 first, then pick a category: the filter change resets paging.
    await user.click(screen.getByRole('button', { name: 'Next page' }))
    await waitFor(() => expect(problemsUrls(fetchMock).at(-1)).toContain('page=1'))

    await user.click(screen.getByRole('button', { name: 'Two Pointers (5)' }))
    await waitFor(() =>
      expect(problemsUrls(fetchMock).at(-1)).toBe(
        '/api/v1/problems?categorySlug=two-pointers&page=0&size=50',
      ),
    )
  })

  it('pagination is envelope-driven (page, totalPages)', async () => {
    const fetchMock = mockCatalogFetch({ echoPage: true })
    const user = userEvent.setup()
    renderProblems()
    await screen.findByText('Two Sum')

    expect(screen.getByText('Page 1 of 3')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled()

    await user.click(screen.getByRole('button', { name: 'Next page' }))
    expect(await screen.findByText('Page 2 of 3')).toBeInTheDocument()
    expect(problemsUrls(fetchMock).at(-1)).toContain('page=1')

    await user.click(screen.getByRole('button', { name: 'Next page' }))
    expect(await screen.findByText('Page 3 of 3')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Next page' })).toBeDisabled()
  })

  it('shows the empty-results state when no problems match', async () => {
    mockCatalogFetch({
      problems: { content: [], page: 0, size: 50, totalElements: 0, totalPages: 0 },
    })
    renderProblems()

    expect(
      await screen.findByText(
        'No problems match the current filters. Try clearing the category or difficulty filter.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByText('0 problems')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Next page' })).not.toBeInTheDocument()
  })

  it('shows the error state when the problems call fails', async () => {
    mockCatalogFetch({
      problems: problemResponse(500, 'Server Error', 'catalog service exploded'),
    })
    renderProblems()

    expect(await screen.findByText('catalog service exploded')).toBeInTheDocument()
    expect(screen.getByLabelText('Problems failed to load')).toBeInTheDocument()
  })
})
