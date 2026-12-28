import { describe, expect, it, vi } from 'vitest'
import type { ReactNode } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderHook, waitFor } from '@testing-library/react'
import { ApiError } from './errors'
import { catalogQueryKeys, useCategories, useProblemDetail, useProblems } from './queries'
import type { Category, PageResponse, ProblemSummary } from './types'
import { jsonResponse, problemResponse } from '../test/helpers'

/**
 * TanStack Query hooks (P5-u2 deliverable 1): stable/normalized query keys
 * (equivalent filter sets hash to ONE cache entry) and hook-level wiring —
 * data resolution, filter pass-through, error -> ApiError.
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

function createWrapper() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: 0 } },
  })
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  }
}

const CATEGORIES: Category[] = [
  {
    id: '00000001-0000-4000-8000-000000000001',
    name: 'Array / String',
    slug: 'array-string',
    position: 1,
    problemCount: 24,
  },
]

const PROBLEM_PAGE: PageResponse<ProblemSummary> = {
  content: [],
  page: 0,
  size: 50,
  totalElements: 0,
  totalPages: 0,
}

describe('catalogQueryKeys', () => {
  it('normalizes filters: undefined entries collapse to the same key', () => {
    expect(catalogQueryKeys.problems({ categorySlug: 'array-string' })).toEqual(
      catalogQueryKeys.problems({
        categorySlug: 'array-string',
        difficulty: undefined,
        page: undefined,
        size: undefined,
      }),
    )
    expect(catalogQueryKeys.problems({})).toEqual(catalogQueryKeys.problems({ page: undefined }))
  })

  it('distinguishes genuinely different filter sets', () => {
    expect(catalogQueryKeys.problems({ difficulty: 'EASY' })).not.toEqual(
      catalogQueryKeys.problems({ difficulty: 'HARD' }),
    )
  })

  it('exposes stable keys for categories, detail and steps', () => {
    expect(catalogQueryKeys.categories()).toEqual(['categories'])
    expect(catalogQueryKeys.problemDetail('two-sum')).toEqual(['problem-detail', 'two-sum'])
    expect(catalogQueryKeys.visualizationSteps('pid')).toEqual(['visualization-steps', 'pid'])
  })
})

describe('catalog query hooks', () => {
  it('useCategories resolves the category array', async () => {
    mockFetch(async () => jsonResponse(200, CATEGORIES))

    const { result } = renderHook(() => useCategories(), { wrapper: createWrapper() })

    await waitFor(() => expect(result.current.isSuccess).toBe(true))
    expect(result.current.data).toEqual(CATEGORIES)
  })

  it('useProblems passes the filters into the request URL', async () => {
    let requestedUrl = ''
    mockFetch(async (url: string) => {
      requestedUrl = url
      return jsonResponse(200, PROBLEM_PAGE)
    })

    const { result } = renderHook(
      () => useProblems({ categorySlug: 'array-string', difficulty: 'EASY', page: 1 }),
      { wrapper: createWrapper() },
    )

    await waitFor(() => expect(result.current.isSuccess).toBe(true))
    expect(requestedUrl).toBe('/api/v1/problems?categorySlug=array-string&difficulty=EASY&page=1')
    expect(result.current.data).toEqual(PROBLEM_PAGE)
  })

  it('useProblemDetail exposes an ApiError for a 404 slug', async () => {
    mockFetch(async () => problemResponse(404, 'Not Found', 'problem not found: ghost-slug'))

    const { result } = renderHook(() => useProblemDetail('ghost-slug'), {
      wrapper: createWrapper(),
    })

    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(result.current.error).toBeInstanceOf(ApiError)
    expect((result.current.error as ApiError).status).toBe(404)
  })
})
