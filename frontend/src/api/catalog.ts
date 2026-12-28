import { apiRequest } from './client'
import type {
  Category,
  PageResponse,
  ProblemDetailResponse,
  ProblemListFilters,
  ProblemSummary,
  VisualizationStepsResponse,
} from './types'

/**
 * Typed endpoint functions for the catalog / learning / visualization surface
 * (P5 unit 2). Everything goes through the shared API client (decision D4):
 * per-request X-Correlation-Id, Bearer injection, RFC 7807 parsing, and the
 * single-flight refresh. Relative /api/v1/** paths only (decision D3).
 */

/** GET /api/v1/categories -> 200 Category[] (23 categories; problemCount sums to 150). */
export function fetchCategories(): Promise<Category[]> {
  return apiRequest<Category[]>('/api/v1/categories')
}

/**
 * GET /api/v1/problems -> 200 flat PageResponse envelope.
 * Undefined filters are omitted from the query string so the server defaults
 * apply (page 0, size 50). Filters compose; invalid difficulty -> 400 problem+json.
 */
export function fetchProblems(
  filters: ProblemListFilters = {},
): Promise<PageResponse<ProblemSummary>> {
  const params = new URLSearchParams()
  if (filters.categorySlug !== undefined) {
    params.set('categorySlug', filters.categorySlug)
  }
  if (filters.difficulty !== undefined) {
    params.set('difficulty', filters.difficulty)
  }
  if (filters.page !== undefined) {
    params.set('page', String(filters.page))
  }
  if (filters.size !== undefined) {
    params.set('size', String(filters.size))
  }
  const query = params.toString()
  const path = query.length > 0 ? `/api/v1/problems?${query}` : '/api/v1/problems'
  return apiRequest<PageResponse<ProblemSummary>>(path)
}

/**
 * GET /api/v1/problems/{slug} -> 200 ProblemDetailResponse. `content` is null
 * for the 149 not-yet-authored problems (D7). Unknown slug -> 404 problem+json
 * (verified live 2026-12-27).
 */
export function fetchProblemDetail(slug: string): Promise<ProblemDetailResponse> {
  return apiRequest<ProblemDetailResponse>(`/api/v1/problems/${encodeURIComponent(slug)}`)
}

/**
 * GET /api/v1/visualizations/{problemId}/steps -> 200 VisualizationStepsResponse.
 * Same relative path as the published `content.visualization.stepsEndpoint`
 * (verified live: stepsEndpoint === `/api/v1/visualizations/<problemId>/steps`).
 * 404 when a problem has no visualization.
 */
export function fetchVisualizationSteps(problemId: string): Promise<VisualizationStepsResponse> {
  return apiRequest<VisualizationStepsResponse>(
    `/api/v1/visualizations/${encodeURIComponent(problemId)}/steps`,
  )
}
