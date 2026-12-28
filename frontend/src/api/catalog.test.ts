import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  fetchCategories,
  fetchProblemDetail,
  fetchProblems,
  fetchVisualizationSteps,
} from './catalog'
import { ApiError } from './errors'
import { clearTokens, setTokens } from '../auth/tokenStore'
import type { Category, PageResponse, ProblemSummary } from './types'
import { UUID_V4_PATTERN, jsonResponse, problemResponse, recordCalls } from '../test/helpers'

/**
 * Catalog/learning/visualization endpoint functions (P5-u2 deliverable 1):
 * query-param serialization (undefined filters omitted), the correlation-id
 * contract on EVERY new call (AC4), Bearer pass-through via the shared
 * client (decision D4), and RFC 7807 -> ApiError.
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

const CATEGORIES: Category[] = [
  {
    id: '00000001-0000-4000-8000-000000000001',
    name: 'Array / String',
    slug: 'array-string',
    position: 1,
    problemCount: 24,
  },
  {
    id: '00000001-0000-4000-8000-000000000005',
    name: 'Hashmap',
    slug: 'hashmap',
    position: 5,
    problemCount: 9,
  },
]

const PROBLEM_PAGE: PageResponse<ProblemSummary> = {
  content: [
    {
      id: '00000002-0000-4000-8000-00000000002c',
      title: 'Two Sum',
      slug: 'two-sum',
      difficulty: 'EASY',
      categoryId: '00000001-0000-4000-8000-000000000005',
      position: 44,
    },
  ],
  page: 0,
  size: 50,
  totalElements: 1,
  totalPages: 1,
}

describe('catalog API functions', () => {
  beforeEach(() => {
    clearTokens()
  })

  it('fetchCategories GETs /api/v1/categories and returns the array', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, CATEGORIES))

    const result = await fetchCategories()

    expect(result).toEqual(CATEGORIES)
    const [call] = recordCalls(fetchMock)
    expect(call.url).toBe('/api/v1/categories')
    expect(call.method).toBe('GET')
  })

  it('fetchProblems omits undefined filters (server defaults apply)', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, PROBLEM_PAGE))

    await fetchProblems({ categorySlug: 'array-string' })

    const [call] = recordCalls(fetchMock)
    expect(call.url).toBe('/api/v1/problems?categorySlug=array-string')
    expect(call.url).not.toContain('difficulty')
    expect(call.url).not.toContain('page')
    expect(call.url).not.toContain('size')
  })

  it('fetchProblems serializes every provided filter', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, PROBLEM_PAGE))

    await fetchProblems({
      categorySlug: 'array-string',
      difficulty: 'EASY',
      page: 2,
      size: 20,
    })

    const [call] = recordCalls(fetchMock)
    expect(call.url).toBe(
      '/api/v1/problems?categorySlug=array-string&difficulty=EASY&page=2&size=20',
    )
  })

  it('fetchProblems sends NO query string for empty filters', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, PROBLEM_PAGE))

    await fetchProblems()

    const [call] = recordCalls(fetchMock)
    expect(call.url).toBe('/api/v1/problems')
  })

  it('fetchProblemDetail targets the slug path and URL-encodes it', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, { id: 'x' }))

    await fetchProblemDetail('two-sum')
    await fetchProblemDetail('a b/c')

    const recorded = recordCalls(fetchMock)
    expect(recorded[0].url).toBe('/api/v1/problems/two-sum')
    expect(recorded[1].url).toBe('/api/v1/problems/a%20b%2Fc')
  })

  it('fetchVisualizationSteps targets the relative steps endpoint', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, { steps: [] }))

    await fetchVisualizationSteps('00000002-0000-4000-8000-00000000002c')

    const [call] = recordCalls(fetchMock)
    expect(call.url).toBe('/api/v1/visualizations/00000002-0000-4000-8000-00000000002c/steps')
  })

  it('carries a fresh UUID v4 X-Correlation-Id on EVERY new catalog call (AC4)', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, CATEGORIES))

    await fetchCategories()
    await fetchProblems({ difficulty: 'HARD' })
    await fetchProblemDetail('3sum')
    await fetchVisualizationSteps('pid-1')

    const recorded = recordCalls(fetchMock)
    expect(recorded).toHaveLength(4)
    const correlationIds: Array<string | null> = []
    for (const call of recorded) {
      const id = call.headers.get('X-Correlation-Id')
      expect(id).toMatch(UUID_V4_PATTERN)
      correlationIds.push(id)
    }
    // Every call gets its OWN fresh id (no reuse).
    expect(new Set(correlationIds).size).toBe(4)
  })

  it('injects the Bearer token on catalog calls when a session exists (D4)', async () => {
    setTokens('access-1', 'refresh-1')
    const fetchMock = mockFetch(async () => jsonResponse(200, CATEGORIES))

    await fetchCategories()
    await fetchProblems()

    for (const call of recordCalls(fetchMock)) {
      expect(call.headers.get('Authorization')).toBe('Bearer access-1')
    }
  })

  it('sends no Authorization header on catalog calls without a session', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, CATEGORIES))

    await fetchCategories()

    const [call] = recordCalls(fetchMock)
    expect(call.headers.get('Authorization')).toBeNull()
  })

  it('maps a 404 problem+json into a typed ApiError (nonexistent slug)', async () => {
    mockFetch(async () =>
      problemResponse(404, 'Not Found', 'problem not found: definitely-not-a-real-slug-xyz'),
    )

    const error: unknown = await fetchProblemDetail('definitely-not-a-real-slug-xyz').catch(
      (caught: unknown) => caught,
    )

    expect(error).toBeInstanceOf(ApiError)
    const apiError = error as ApiError
    expect(apiError.status).toBe(404)
    expect(apiError.userMessage).toBe('problem not found: definitely-not-a-real-slug-xyz')
  })

  it('maps an invalid-difficulty 400 problem+json into a typed ApiError', async () => {
    mockFetch(async () =>
      problemResponse(400, 'Bad Request', 'request validation failed: problems.difficulty'),
    )

    const error: unknown = await fetchProblems({ difficulty: 'EXTREME' as 'EASY' }).catch(
      (caught: unknown) => caught,
    )

    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(400)
  })
})
