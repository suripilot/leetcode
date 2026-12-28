import { apiRequest } from './client'
import type {
  PageResponse,
  SubmissionAcceptedResponse,
  SubmissionRequestBody,
  SubmissionResultResponse,
} from './types'

/**
 * Typed endpoint functions for the execution surface (P5 unit 3): run/submit
 * a solution, poll the result by mode, and read the submission history.
 * Everything goes through the shared API client (decision D4) and the
 * relative /api/v1/** paths (decision D3).
 */

/** Server-side bound on the code field (`@Size(max = 65536)`); mirrored client-side. */
export const MAX_CODE_LENGTH = 65536

/** P5 judges Java only: `language` must be "java" (case-insensitive server-side). */
export const JUDGING_LANGUAGE = 'java'

/**
 * POST /api/v1/submissions -> 202 `{submissionId, status: "QUEUED"}`.
 * Full judging including hidden cases. Body: `{problemId, language: "java",
 * code}`; any other language -> 400 problem+json.
 */
export function submitSolution(
  request: SubmissionRequestBody,
): Promise<SubmissionAcceptedResponse> {
  return apiRequest<SubmissionAcceptedResponse>('/api/v1/submissions', {
    method: 'POST',
    body: request,
  })
}

/**
 * POST /api/v1/executions -> 202, the SAME body + response shape as submit
 * (the acceptance field is `submissionId` on both endpoints). Visible-cases-only
 * dry run.
 */
export function executeRun(request: SubmissionRequestBody): Promise<SubmissionAcceptedResponse> {
  return apiRequest<SubmissionAcceptedResponse>('/api/v1/executions', {
    method: 'POST',
    body: request,
  })
}

/** GET /api/v1/submissions/{id} -> result envelope (SOLUTION_SUBMIT leg). */
export function fetchSubmissionResult(submissionId: string): Promise<SubmissionResultResponse> {
  return apiRequest<SubmissionResultResponse>(
    `/api/v1/submissions/${encodeURIComponent(submissionId)}`,
  )
}

/** GET /api/v1/executions/{id} -> result envelope (SOLUTION_EXECUTE leg). */
export function fetchExecutionResult(executionId: string): Promise<SubmissionResultResponse> {
  return apiRequest<SubmissionResultResponse>(
    `/api/v1/executions/${encodeURIComponent(executionId)}`,
  )
}

/** Query filters for the submission history; undefined entries are omitted. */
export interface SubmissionHistoryFilters {
  problemId?: string
  page?: number
  size?: number
}

/**
 * GET /api/v1/submissions?problemId&page&size -> flat PageResponse envelope of
 * result envelopes, newest first, size 1-100. NOT mode-filtered: RUN
 * executions and SUBMITs both appear (distinguish via the `mode` field).
 */
export function fetchSubmissionHistory(
  filters: SubmissionHistoryFilters = {},
): Promise<PageResponse<SubmissionResultResponse>> {
  const params = new URLSearchParams()
  if (filters.problemId !== undefined) {
    params.set('problemId', filters.problemId)
  }
  if (filters.page !== undefined) {
    params.set('page', String(filters.page))
  }
  if (filters.size !== undefined) {
    params.set('size', String(filters.size))
  }
  const query = params.toString()
  const path = query.length > 0 ? `/api/v1/submissions?${query}` : '/api/v1/submissions'
  return apiRequest<PageResponse<SubmissionResultResponse>>(path)
}
