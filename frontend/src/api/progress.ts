import { apiRequest } from './client'
import type { BookmarkResponse, Note, ProblemProgress, ProgressSummary } from './types'

/**
 * Typed endpoint functions for the progress surface (P5 unit 3, brief P4b
 * decision D7): summary aggregates, per-problem state, bookmarks, and notes.
 * Owner-scoped throughout; all progress endpoints require PROBLEM_VIEW.
 * Everything goes through the shared API client (decision D4).
 */

/** Note body bound: 1-4000 chars; a violation -> 400 problem+json. */
export const NOTE_MAX_LENGTH = 4000

/** GET /api/v1/progress/summary -> aggregates + the streak row. */
export function fetchProgressSummary(): Promise<ProgressSummary> {
  return apiRequest<ProgressSummary>('/api/v1/progress/summary')
}

/**
 * GET /api/v1/progress/{problemId} -> per-problem state. Never attempted ->
 * 200 with `status: null` (decision D7 of P4), NOT 404.
 */
export function fetchProblemProgress(problemId: string): Promise<ProblemProgress> {
  return apiRequest<ProblemProgress>(`/api/v1/progress/${encodeURIComponent(problemId)}`)
}

/**
 * POST /api/v1/progress/{problemId}/bookmark -> 200 `{problemId, bookmarked:
 * true}` — idempotent upsert.
 */
export function addBookmark(problemId: string): Promise<BookmarkResponse> {
  return apiRequest<BookmarkResponse>(
    `/api/v1/progress/${encodeURIComponent(problemId)}/bookmark`,
    {
      method: 'POST',
    },
  )
}

/** DELETE /api/v1/progress/{problemId}/bookmark -> 204 — idempotent. */
export function removeBookmark(problemId: string): Promise<void> {
  return apiRequest<void>(`/api/v1/progress/${encodeURIComponent(problemId)}/bookmark`, {
    method: 'DELETE',
  })
}

/** GET /api/v1/progress/{problemId}/notes -> Note[] oldest first. */
export function fetchNotes(problemId: string): Promise<Note[]> {
  return apiRequest<Note[]>(`/api/v1/progress/${encodeURIComponent(problemId)}/notes`)
}

/** POST /api/v1/progress/{problemId}/notes body `{body}` (1-4000) -> 201 note. */
export function createNote(problemId: string, body: string): Promise<Note> {
  return apiRequest<Note>(`/api/v1/progress/${encodeURIComponent(problemId)}/notes`, {
    method: 'POST',
    body: { body },
  })
}

/** PUT /api/v1/progress/notes/{noteId} body `{body}` -> 200 note; foreign/unknown -> 404. */
export function updateNote(noteId: string, body: string): Promise<Note> {
  return apiRequest<Note>(`/api/v1/progress/notes/${encodeURIComponent(noteId)}`, {
    method: 'PUT',
    body: { body },
  })
}

/** DELETE /api/v1/progress/notes/{noteId} -> 204; foreign/unknown -> 404. */
export function deleteNote(noteId: string): Promise<void> {
  return apiRequest<void>(`/api/v1/progress/notes/${encodeURIComponent(noteId)}`, {
    method: 'DELETE',
  })
}
