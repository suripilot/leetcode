import { useEffect, useRef } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  fetchCategories,
  fetchProblemDetail,
  fetchProblems,
  fetchVisualizationSteps,
} from './catalog'
import {
  executeRun,
  fetchExecutionResult,
  fetchSubmissionHistory,
  fetchSubmissionResult,
  JUDGING_LANGUAGE,
  submitSolution,
  type SubmissionHistoryFilters,
} from './execution'
import {
  addBookmark,
  createNote,
  deleteNote,
  fetchNotes,
  fetchProblemProgress,
  fetchProgressSummary,
  removeBookmark,
  updateNote,
} from './progress'
import { ApiError } from './errors'
import type { ProblemListFilters, SubmissionMode } from './types'

/**
 * TanStack Query hooks for the catalog + execution + progress surfaces (P5
 * units 2-3). Stable query keys: filter objects are normalized to
 * defined-only entries, so equivalent filter sets hash to one cache entry
 * (TanStack v5 hashes object keys structurally).
 */

export const catalogQueryKeys = {
  categories: () => ['categories'] as const,
  problems: (filters: ProblemListFilters) => ['problems', normalizedFilters(filters)] as const,
  problemDetail: (slug: string) => ['problem-detail', slug] as const,
  visualizationSteps: (problemId: string) => ['visualization-steps', problemId] as const,
}

export const progressQueryKeys = {
  summary: () => ['progress', 'summary'] as const,
  problem: (problemId: string) => ['progress', 'problem', problemId] as const,
  notes: (problemId: string) => ['progress', 'notes', problemId] as const,
}

export const submissionsQueryKeys = {
  history: (filters: SubmissionHistoryFilters) =>
    ['submissions', 'history', normalizedHistoryFilters(filters)] as const,
  result: (mode: SubmissionMode, submissionId: string) =>
    ['submissions', 'result', mode, submissionId] as const,
}

function normalizedFilters(filters: ProblemListFilters): Record<string, string | number> {
  const normalized: Record<string, string | number> = {}
  if (filters.categorySlug !== undefined) {
    normalized.categorySlug = filters.categorySlug
  }
  if (filters.difficulty !== undefined) {
    normalized.difficulty = filters.difficulty
  }
  if (filters.page !== undefined) {
    normalized.page = filters.page
  }
  if (filters.size !== undefined) {
    normalized.size = filters.size
  }
  return normalized
}

function normalizedHistoryFilters(
  filters: SubmissionHistoryFilters,
): Record<string, string | number> {
  const normalized: Record<string, string | number> = {}
  if (filters.problemId !== undefined) {
    normalized.problemId = filters.problemId
  }
  if (filters.page !== undefined) {
    normalized.page = filters.page
  }
  if (filters.size !== undefined) {
    normalized.size = filters.size
  }
  return normalized
}

export function useCategories() {
  return useQuery({
    queryKey: catalogQueryKeys.categories(),
    queryFn: fetchCategories,
  })
}

export function useProblems(filters: ProblemListFilters = {}) {
  return useQuery({
    queryKey: catalogQueryKeys.problems(filters),
    queryFn: () => fetchProblems(filters),
  })
}

export function useProblemDetail(slug: string) {
  return useQuery({
    queryKey: catalogQueryKeys.problemDetail(slug),
    queryFn: () => fetchProblemDetail(slug),
  })
}

export function useVisualizationSteps(problemId: string) {
  return useQuery({
    queryKey: catalogQueryKeys.visualizationSteps(problemId),
    queryFn: () => fetchVisualizationSteps(problemId),
  })
}

// --- Progress + notes (P5 unit 3, brief P5-u3 deliverable 3) ---------------------

export function useProgressSummary() {
  return useQuery({
    queryKey: progressQueryKeys.summary(),
    queryFn: fetchProgressSummary,
  })
}

export function useProblemProgress(problemId: string) {
  return useQuery({
    queryKey: progressQueryKeys.problem(problemId),
    queryFn: () => fetchProblemProgress(problemId),
  })
}

export function useNotes(problemId: string) {
  return useQuery({
    queryKey: progressQueryKeys.notes(problemId),
    queryFn: () => fetchNotes(problemId),
  })
}

/** Bookmark add/remove for one problem; invalidates the per-problem query. */
export function useBookmarkMutation(problemId: string, bookmarked: boolean) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: async (): Promise<void> => {
      if (bookmarked) {
        await removeBookmark(problemId)
        return
      }
      await addBookmark(problemId)
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: progressQueryKeys.problem(problemId) })
    },
  })
}

/** Create a note; invalidates the notes list + the per-problem query. */
export function useCreateNoteMutation(problemId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: string) => createNote(problemId, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: progressQueryKeys.notes(problemId) })
      void queryClient.invalidateQueries({ queryKey: progressQueryKeys.problem(problemId) })
    },
  })
}

/** Edit a note in place by `noteId`; a 404 (foreign/unknown) refreshes the list. */
export function useUpdateNoteMutation(problemId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ noteId, body }: { noteId: string; body: string }) => updateNote(noteId, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: progressQueryKeys.notes(problemId) })
      void queryClient.invalidateQueries({ queryKey: progressQueryKeys.problem(problemId) })
    },
    onError: (error: Error) => {
      if (error instanceof ApiError && error.status === 404) {
        void queryClient.invalidateQueries({ queryKey: progressQueryKeys.notes(problemId) })
      }
    },
  })
}

/** Delete a note; a 404 (foreign/unknown) refreshes the list (brief: graceful). */
export function useDeleteNoteMutation(problemId: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (noteId: string) => deleteNote(noteId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: progressQueryKeys.notes(problemId) })
      void queryClient.invalidateQueries({ queryKey: progressQueryKeys.problem(problemId) })
    },
    onError: (error: Error) => {
      if (error instanceof ApiError && error.status === 404) {
        void queryClient.invalidateQueries({ queryKey: progressQueryKeys.notes(problemId) })
      }
    },
  })
}

// --- Execution (P5 unit 3, brief P5-u3 deliverables 1-2) -------------------------

/** Poll cadence for run/submit results: ~2-3 s (brief § Environment notes). */
export const SUBMISSION_POLL_INTERVAL_MS = 2500

/** Generous polling ceiling (~120 s); past it the poll stops and the UI warns. */
export const SUBMISSION_POLL_CEILING_MS = 120_000

/**
 * Poll one run/submit result until a terminal status (COMPLETED/FAILED) or
 * the ~120 s ceiling. `mode` picks the leg: SUBMIT -> /api/v1/submissions/{id},
 * RUN -> /api/v1/executions/{id}. Passing `null` disables the query (the
 * workspace holds no in-flight judgement).
 *
 * A SUBMIT reaching COMPLETED/ACCEPTED invalidates every `progress` query
 * (summary + per-problem + notes) so the learning-page panel and the dashboard
 * reflect the delta live (brief § deliverable 1).
 */
export function useSubmissionResult(mode: SubmissionMode | null, submissionId: string | null) {
  const queryClient = useQueryClient()
  const pollRef = useRef<{ id: string | null; startedAt: number }>({ id: null, startedAt: 0 })
  const invalidatedRef = useRef<string | null>(null)

  // A new submission id restarts the ceiling clock.
  if (submissionId !== pollRef.current.id) {
    pollRef.current = { id: submissionId, startedAt: Date.now() }
  }

  const result = useQuery({
    queryKey:
      mode !== null && submissionId !== null
        ? submissionsQueryKeys.result(mode, submissionId)
        : (['submissions', 'result', 'idle'] as const),
    queryFn: () => {
      if (mode === null || submissionId === null) {
        return Promise.reject(new Error('Submission result polling is disabled'))
      }
      return mode === 'SUBMIT'
        ? fetchSubmissionResult(submissionId)
        : fetchExecutionResult(submissionId)
    },
    enabled: mode !== null && submissionId !== null,
    refetchInterval: (observer) => {
      const status = observer.state.data?.status
      if (status === 'COMPLETED' || status === 'FAILED') {
        return false
      }
      if (Date.now() - pollRef.current.startedAt > SUBMISSION_POLL_CEILING_MS) {
        return false
      }
      return SUBMISSION_POLL_INTERVAL_MS
    },
  })

  const data = result.data
  useEffect(() => {
    if (
      mode !== 'SUBMIT' ||
      submissionId === null ||
      data === undefined ||
      data.status !== 'COMPLETED' ||
      data.verdict !== 'ACCEPTED' ||
      invalidatedRef.current === submissionId
    ) {
      return
    }
    invalidatedRef.current = submissionId
    void queryClient.invalidateQueries({ queryKey: ['progress'] })
  }, [mode, submissionId, data, queryClient])

  return result
}

/** Submission history (newest first) with an optional problemId filter. */
export function useSubmissionHistory(filters: SubmissionHistoryFilters = {}) {
  return useQuery({
    queryKey: submissionsQueryKeys.history(filters),
    queryFn: () => fetchSubmissionHistory(filters),
  })
}

/**
 * POST /api/v1/executions — visible-cases-only run of the current code
 * (P5-u3a deliverable 2). The workspace then polls the result with
 * `useSubmissionResult('RUN', submissionId)`.
 */
export function useExecuteRunMutation(problemId: string) {
  return useMutation({
    mutationFn: (code: string) => executeRun({ problemId, language: JUDGING_LANGUAGE, code }),
  })
}

/**
 * POST /api/v1/submissions — full judging including hidden cases. The result
 * hook invalidates the progress queries once the verdict is ACCEPTED
 * (deliverable 1); 3b wires the panel UI.
 */
export function useSubmitMutation(problemId: string) {
  return useMutation({
    mutationFn: (code: string) => submitSolution({ problemId, language: JUDGING_LANGUAGE, code }),
  })
}
