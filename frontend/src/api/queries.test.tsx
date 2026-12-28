import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ReactNode } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, renderHook, waitFor } from '@testing-library/react'
import { ApiError } from './errors'
import {
  catalogQueryKeys,
  SUBMISSION_POLL_INTERVAL_MS,
  submissionsQueryKeys,
  useCategories,
  useProblemDetail,
  useProblems,
  useSubmissionHistory,
  useSubmissionResult,
} from './queries'
import { executeRun, submitSolution } from './execution'
import type { Category, PageResponse, ProblemSummary, SubmissionResultResponse } from './types'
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

// --- Execution surface (P5-u3a deliverable 1) ------------------------------------

const EXECUTION_PROBLEM_ID = '00000002-0000-4000-8000-00000000002c'

const RESULT_QUEUED: SubmissionResultResponse = {
  submissionId: 'exec-1',
  problemId: EXECUTION_PROBLEM_ID,
  language: 'java',
  mode: 'RUN',
  status: 'QUEUED',
  verdict: null,
  visibleTests: null,
  message: null,
  executionTimeMs: null,
  createdAt: '2026-12-27T20:00:00Z',
  completedAt: null,
}

const RESULT_ACCEPTED: SubmissionResultResponse = {
  ...RESULT_QUEUED,
  status: 'COMPLETED',
  verdict: 'ACCEPTED',
  visibleTests: [],
  executionTimeMs: 7,
  completedAt: '2026-12-27T20:00:02Z',
}

describe('execution API layer', () => {
  it('submitSolution / executeRun POST the judged payload to their endpoints', async () => {
    const fetchMock = mockFetch(async () =>
      jsonResponse(202, { submissionId: 'exec-1', status: 'QUEUED' }),
    )
    const body = { problemId: EXECUTION_PROBLEM_ID, language: 'java', code: 'class Solution {}' }

    await submitSolution(body)
    await executeRun(body)

    expect(fetchMock.mock.calls.map((call) => call[0])).toEqual([
      '/api/v1/submissions',
      '/api/v1/executions',
    ])
    for (const call of fetchMock.mock.calls) {
      expect(call[1]?.method).toBe('POST')
      expect(JSON.parse(String(call[1]?.body))).toEqual(body)
    }
  })
})

describe('submissionsQueryKeys', () => {
  it('normalizes history filters and keys results by mode + id', () => {
    expect(submissionsQueryKeys.history({ problemId: 'p' })).toEqual(
      submissionsQueryKeys.history({ problemId: 'p', page: undefined, size: undefined }),
    )
    expect(submissionsQueryKeys.history({ page: 1 })).not.toEqual(
      submissionsQueryKeys.history({ page: 2 }),
    )
    expect(submissionsQueryKeys.result('RUN', 'x')).toEqual(['submissions', 'result', 'RUN', 'x'])
  })
})

describe('useSubmissionResult polling (fake timers)', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  it('polls at the ~2.5 s cadence until a terminal status, then stops', async () => {
    vi.useFakeTimers()
    let pollCount = 0
    mockFetch(async () => {
      pollCount += 1
      return jsonResponse(200, pollCount === 1 ? RESULT_QUEUED : RESULT_ACCEPTED)
    })

    const { result } = renderHook(() => useSubmissionResult('RUN', 'exec-1'), {
      wrapper: createWrapper(),
    })

    // The initial fetch fires on mount.
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0)
    })
    expect(result.current.data?.status).toBe('QUEUED')
    expect(pollCount).toBe(1)

    // One interval later the verdict lands; polling then stops.
    await act(async () => {
      await vi.advanceTimersByTimeAsync(SUBMISSION_POLL_INTERVAL_MS)
    })
    expect(result.current.data?.status).toBe('COMPLETED')
    expect(result.current.data?.verdict).toBe('ACCEPTED')
    expect(pollCount).toBe(2)

    await act(async () => {
      await vi.advanceTimersByTimeAsync(10_000)
    })
    expect(pollCount).toBe(2)
  })

  it('stops polling past the ~120 s ceiling while still QUEUED', async () => {
    vi.useFakeTimers()
    let pollCount = 0
    mockFetch(async () => {
      pollCount += 1
      return jsonResponse(200, RESULT_QUEUED)
    })

    renderHook(() => useSubmissionResult('RUN', 'exec-2'), {
      wrapper: createWrapper(),
    })

    await act(async () => {
      await vi.advanceTimersByTimeAsync(0)
    })
    expect(pollCount).toBe(1)

    // Below the ceiling: polling continues.
    await act(async () => {
      await vi.advanceTimersByTimeAsync(60_000)
    })
    expect(pollCount).toBeGreaterThan(1)

    // Past the ceiling: the interval callback returns false; the chain stops.
    await act(async () => {
      await vi.advanceTimersByTimeAsync(120_000)
    })
    const pollsAtCeiling = pollCount
    await act(async () => {
      await vi.advanceTimersByTimeAsync(30_000)
    })
    expect(pollCount).toBe(pollsAtCeiling)
  })

  it('invalidates progress queries once a SUBMIT leg is ACCEPTED', async () => {
    vi.useFakeTimers()
    mockFetch(async () =>
      jsonResponse(200, { ...RESULT_ACCEPTED, submissionId: 'sub-1', mode: 'SUBMIT' }),
    )
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false, staleTime: 0 } },
    })
    const invalidateSpy = vi.spyOn(queryClient, 'invalidateQueries')
    function Wrapper({ children }: { children: ReactNode }) {
      return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    }

    renderHook(() => useSubmissionResult('SUBMIT', 'sub-1'), { wrapper: Wrapper })
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0)
    })
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ['progress'] })
  })

  it('does NOT invalidate progress for a RUN leg', async () => {
    vi.useFakeTimers()
    mockFetch(async () => jsonResponse(200, RESULT_ACCEPTED))
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false, staleTime: 0 } },
    })
    const invalidateSpy = vi.spyOn(queryClient, 'invalidateQueries')
    function Wrapper({ children }: { children: ReactNode }) {
      return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    }

    renderHook(() => useSubmissionResult('RUN', 'exec-1'), { wrapper: Wrapper })
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0)
    })
    expect(invalidateSpy).not.toHaveBeenCalled()
  })
})

describe('useSubmissionHistory', () => {
  it('builds the filtered query URL', async () => {
    let requestedUrl = ''
    const page: PageResponse<SubmissionResultResponse> = {
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
    }
    mockFetch(async (url: string) => {
      requestedUrl = url
      return jsonResponse(200, page)
    })

    const { result } = renderHook(
      () => useSubmissionHistory({ problemId: EXECUTION_PROBLEM_ID, page: 0, size: 20 }),
      { wrapper: createWrapper() },
    )

    await waitFor(() => expect(result.current.isSuccess).toBe(true))
    expect(requestedUrl).toBe(
      `/api/v1/submissions?problemId=${EXECUTION_PROBLEM_ID}&page=0&size=20`,
    )
    expect(result.current.data).toEqual(page)
  })
})
