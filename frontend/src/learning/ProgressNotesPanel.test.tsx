import { describe, expect, it, vi } from 'vitest'
import { fireEvent, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ProgressNotesPanel } from './ProgressNotesPanel'
import { NOTE_MAX_LENGTH } from '../api/progress'
import { jsonResponse, problemResponse } from '../test/helpers'
import { renderWithQuery } from '../test/harness'
import type { Note, ProblemProgress } from '../api/types'

/**
 * P5-u3b deliverable 1 + AC2: the learning-page progress panel. The API
 * layer is exercised through a fetch mock mirroring the verified server
 * shapes (status null when never attempted, bookmark idempotency, notes
 * oldest-first with `noteId`, 400/404 problem+json). Covered: status-badge
 * states incl. null, bookmark toggle both ways + pending, notes
 * add/edit/delete, the x/4000 counter + client-side bound rejection
 * (0 and 4001 chars), the 404 list-refresh path, loading/error/empty states.
 */

const PROBLEM_ID = '00000002-0000-4000-8000-00000000002c'
const NOTES_URL = `/api/v1/progress/${PROBLEM_ID}/notes`
const BOOKMARK_URL = `/api/v1/progress/${PROBLEM_ID}/bookmark`
const PROGRESS_URL = `/api/v1/progress/${PROBLEM_ID}`

function mockFetch(implementation: (url: string, init?: RequestInit) => Promise<Response>) {
  const fetchMock = vi.fn(implementation)
  Object.defineProperty(globalThis, 'fetch', {
    value: fetchMock,
    configurable: true,
    writable: true,
  })
  return fetchMock
}

function progressFixture(overrides: Partial<ProblemProgress> = {}): ProblemProgress {
  return {
    problemId: PROBLEM_ID,
    status: null,
    attempts: 0,
    acceptedCount: 0,
    solvedAt: null,
    lastSubmittedAt: null,
    bookmarked: false,
    ...overrides,
  }
}

function noteFixture(overrides: Partial<Note> = {}): Note {
  return {
    noteId: 'note-1',
    problemId: PROBLEM_ID,
    body: 'Brute force first.',
    createdAt: '2026-12-26T10:00:00Z',
    updatedAt: '2026-12-26T10:00:00Z',
    ...overrides,
  }
}

/**
 * In-memory stand-in for the progress service: mutations change the mutable
 * state, so the refetches after invalidation reflect the new server truth.
 */
function mockProgressService(options: { progress?: ProblemProgress; notes?: Note[] } = {}) {
  let progress = options.progress ?? progressFixture()
  let notes = options.notes ?? []
  const fetchMock = mockFetch(async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    if (url === NOTES_URL && method === 'GET') {
      return jsonResponse(200, notes)
    }
    if (url === NOTES_URL && method === 'POST') {
      const body = JSON.parse(String(init?.body)) as { body: string }
      const note = noteFixture({ noteId: `note-${String(notes.length + 1)}`, body: body.body })
      notes = [...notes, note]
      return jsonResponse(201, note)
    }
    if (url.startsWith('/api/v1/progress/notes/') && method === 'PUT') {
      const noteId = decodeURIComponent(url.slice('/api/v1/progress/notes/'.length))
      const body = JSON.parse(String(init?.body)) as { body: string }
      const target = notes.find((note) => note.noteId === noteId)
      if (target === undefined) {
        return problemResponse(404, 'Not Found', `note not found: ${noteId}`)
      }
      const updated: Note = { ...target, body: body.body, updatedAt: '2026-12-27T09:00:00Z' }
      notes = notes.map((note) => (note.noteId === noteId ? updated : note))
      return jsonResponse(200, updated)
    }
    if (url.startsWith('/api/v1/progress/notes/') && method === 'DELETE') {
      const noteId = decodeURIComponent(url.slice('/api/v1/progress/notes/'.length))
      if (!notes.some((note) => note.noteId === noteId)) {
        return problemResponse(404, 'Not Found', `note not found: ${noteId}`)
      }
      notes = notes.filter((note) => note.noteId !== noteId)
      return jsonResponse(204, undefined)
    }
    if (url === BOOKMARK_URL && method === 'POST') {
      progress = { ...progress, bookmarked: true }
      return jsonResponse(200, { problemId: PROBLEM_ID, bookmarked: true })
    }
    if (url === BOOKMARK_URL && method === 'DELETE') {
      progress = { ...progress, bookmarked: false }
      return jsonResponse(204, undefined)
    }
    if (url === PROGRESS_URL && method === 'GET') {
      return jsonResponse(200, progress)
    }
    throw new Error(`unexpected URL ${url}`)
  })
  return fetchMock
}

function renderPanel() {
  return renderWithQuery(<ProgressNotesPanel problemId={PROBLEM_ID} />)
}

function callsTo(mock: { mock: { calls: unknown[][] } }, url: string, method: string): number {
  return mock.mock.calls.filter((call) => {
    const [calledUrl, init] = call as [string, RequestInit | undefined]
    return calledUrl === url && (init?.method ?? 'GET') === method
  }).length
}

describe('ProgressNotesPanel — status badge (null-safe)', () => {
  it('renders "Never attempted" + zeroed stats for a never-attempted problem', async () => {
    mockProgressService()
    renderPanel()

    expect(await screen.findByText('Never attempted')).toBeInTheDocument()
    expect(screen.getByText('Attempts: 0 · Accepted submissions: 0')).toBeInTheDocument()
    expect(screen.getByText('Solved: — · Last submitted: —')).toBeInTheDocument()
  })

  it('renders the ATTEMPTED badge with attempts and the last-submitted timestamp', async () => {
    mockProgressService({
      progress: progressFixture({
        status: 'ATTEMPTED',
        attempts: 2,
        acceptedCount: 0,
        lastSubmittedAt: '2026-12-26T08:30:00Z',
      }),
    })
    renderPanel()

    expect(await screen.findByText('Attempted')).toBeInTheDocument()
    expect(screen.getByText('Attempts: 2 · Accepted submissions: 0')).toBeInTheDocument()
    const stats = screen.getByText(/Solved: .*Last submitted:/)
    expect(stats.textContent).not.toContain('Last submitted: —')
  })

  it('renders the SOLVED badge with the solved timestamp', async () => {
    mockProgressService({
      progress: progressFixture({
        status: 'SOLVED',
        attempts: 3,
        acceptedCount: 1,
        solvedAt: '2026-12-26T12:00:00Z',
        lastSubmittedAt: '2026-12-26T12:00:00Z',
      }),
    })
    renderPanel()

    expect(await screen.findByText('Solved')).toBeInTheDocument()
    expect(screen.getByText('Attempts: 3 · Accepted submissions: 1')).toBeInTheDocument()
    // Locale-dependent timestamp format: assert "digit-led", never the em dash.
    expect(screen.getByText(/^Solved: \d.*Last submitted: \d/)).toBeInTheDocument()
  })
})

describe('ProgressNotesPanel — bookmark toggle', () => {
  it('adds a bookmark (POST) and flips to the Bookmarked state after the refetch', async () => {
    const user = userEvent.setup()
    const fetchMock = mockProgressService()
    renderPanel()

    const button = await screen.findByRole('button', { name: 'Bookmark' })
    expect(button).toHaveAttribute('aria-pressed', 'false')
    await user.click(button)

    expect(await screen.findByRole('button', { name: 'Bookmarked' })).toHaveAttribute(
      'aria-pressed',
      'true',
    )
    expect(callsTo(fetchMock, BOOKMARK_URL, 'POST')).toBe(1)
  })

  it('removes a bookmark (DELETE) and flips back to the Bookmark state', async () => {
    const user = userEvent.setup()
    const fetchMock = mockProgressService({ progress: progressFixture({ bookmarked: true }) })
    renderPanel()

    const button = await screen.findByRole('button', { name: 'Bookmarked' })
    await user.click(button)

    expect(await screen.findByRole('button', { name: 'Bookmark' })).toHaveAttribute(
      'aria-pressed',
      'false',
    )
    expect(callsTo(fetchMock, BOOKMARK_URL, 'DELETE')).toBe(1)
  })

  it('disables the toggle while the bookmark call is in flight (pending)', async () => {
    const user = userEvent.setup()
    let release: (response: Response) => void = () => undefined
    const gate = new Promise<Response>((resolve) => {
      release = resolve
    })
    let bookmarked = false
    mockFetch(async (url: string, init?: RequestInit) => {
      const method = init?.method ?? 'GET'
      if (url === NOTES_URL) {
        return jsonResponse(200, [])
      }
      if (url === BOOKMARK_URL && method === 'POST') {
        bookmarked = true
        return gate
      }
      if (url === PROGRESS_URL) {
        return jsonResponse(200, progressFixture({ bookmarked }))
      }
      throw new Error(`unexpected URL ${url}`)
    })
    renderPanel()

    const button = await screen.findByRole('button', { name: 'Bookmark' })
    await user.click(button)
    expect(screen.getByRole('button', { name: 'Bookmark' })).toBeDisabled()

    release(jsonResponse(200, { problemId: PROBLEM_ID, bookmarked: true }))
    expect(await screen.findByRole('button', { name: 'Bookmarked' })).toBeEnabled()
  })
})

describe('ProgressNotesPanel — notes CRUD', () => {
  it('adds a note: counter ticks, POST carries the body, list refreshes, input clears', async () => {
    const user = userEvent.setup()
    const fetchMock = mockProgressService()
    renderPanel()

    expect(await screen.findByText('No notes yet.')).toBeInTheDocument()
    const input = screen.getByLabelText('New note body')
    expect(screen.getByText(`0/${String(NOTE_MAX_LENGTH)}`)).toBeInTheDocument()

    await user.type(input, 'Hashmap in one pass.')
    expect(screen.getByText('20/4000')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Add note' }))

    expect(callsTo(fetchMock, NOTES_URL, 'POST')).toBe(1)
    const postCall = fetchMock.mock.calls.find((call) => {
      const [url, init] = call as [string, RequestInit | undefined]
      return url === NOTES_URL && init?.method === 'POST'
    })
    expect(JSON.parse(String(postCall?.[1]?.body))).toEqual({ body: 'Hashmap in one pass.' })
    expect(await screen.findByText('Hashmap in one pass.')).toBeInTheDocument()
    expect(input).toHaveValue('')
  })

  it('edits a note in place: PUT by noteId, updated body + timestamp replace the row', async () => {
    const user = userEvent.setup()
    const fetchMock = mockProgressService({ notes: [noteFixture()] })
    renderPanel()

    await user.click(await screen.findByRole('button', { name: 'Edit note' }))
    const editInput = screen.getByLabelText('Edited note body')
    expect(editInput).toHaveValue('Brute force first.')

    await user.clear(editInput)
    await user.type(editInput, 'One-pass hashmap.')
    await user.click(screen.getByRole('button', { name: 'Save note' }))

    expect(callsTo(fetchMock, '/api/v1/progress/notes/note-1', 'PUT')).toBe(1)
    expect(await screen.findByText('One-pass hashmap.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Save note' })).not.toBeInTheDocument()
  })

  it('deletes a note: DELETE by noteId and the row disappears', async () => {
    const user = userEvent.setup()
    const fetchMock = mockProgressService({ notes: [noteFixture()] })
    renderPanel()

    await user.click(await screen.findByRole('button', { name: 'Delete note' }))

    expect(callsTo(fetchMock, '/api/v1/progress/notes/note-1', 'DELETE')).toBe(1)
    expect(await screen.findByText('No notes yet.')).toBeInTheDocument()
  })

  it('handles a 404 on delete gracefully: list refresh + explanatory message', async () => {
    const user = userEvent.setup()
    // The server no longer knows the note: DELETE answers 404 while the list
    // keeps its (stale) content — the hook must refresh it anyway.
    const fetchMock = mockFetch(async (url: string, init?: RequestInit) => {
      const method = init?.method ?? 'GET'
      if (url === NOTES_URL && method === 'GET') {
        return jsonResponse(200, [noteFixture()])
      }
      if (url.startsWith('/api/v1/progress/notes/') && method === 'DELETE') {
        return problemResponse(404, 'Not Found', 'note not found')
      }
      if (url === PROGRESS_URL) {
        return jsonResponse(200, progressFixture())
      }
      throw new Error(`unexpected URL ${url}`)
    })
    renderPanel()

    await user.click(await screen.findByRole('button', { name: 'Delete note' }))

    expect(
      await screen.findByText('That note no longer exists — the list has been refreshed.'),
    ).toBeInTheDocument()
    // The 404 triggered the hook's list refresh (a second notes GET).
    expect(callsTo(fetchMock, NOTES_URL, 'GET')).toBeGreaterThanOrEqual(2)
  })
})

describe('ProgressNotesPanel — client-side bound mirror (noValidate)', () => {
  it('blocks an empty note before any call', async () => {
    const user = userEvent.setup()
    const fetchMock = mockProgressService()
    renderPanel()
    await screen.findByText('No notes yet.')

    await user.click(screen.getByRole('button', { name: 'Add note' }))

    expect(screen.getByText('A note cannot be empty.')).toBeInTheDocument()
    expect(callsTo(fetchMock, NOTES_URL, 'POST')).toBe(0)
  })

  it(`blocks a ${String(NOTE_MAX_LENGTH + 1)}-char note before any call (counter goes red)`, async () => {
    const user = userEvent.setup()
    const fetchMock = mockProgressService()
    renderPanel()
    await screen.findByText('No notes yet.')

    const input = screen.getByLabelText('New note body')
    // jsdom has no clipboard implementation: set the value through a change
    // event (user-event's paste cannot insert text here).
    fireEvent.change(input, { target: { value: 'x'.repeat(NOTE_MAX_LENGTH + 1) } })
    expect(screen.getByText(`${String(NOTE_MAX_LENGTH + 1)}/4000`)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Add note' }))

    expect(
      screen.getByText(`A note must be at most ${String(NOTE_MAX_LENGTH)} characters.`),
    ).toBeInTheDocument()
    expect(callsTo(fetchMock, NOTES_URL, 'POST')).toBe(0)
  })
})

describe('ProgressNotesPanel — loading / error / empty states', () => {
  it('shows skeletons while progress and notes are in flight', async () => {
    let releaseProgress: (response: Response) => void = () => undefined
    let releaseNotes: (response: Response) => void = () => undefined
    const progressGate = new Promise<Response>((resolve) => {
      releaseProgress = resolve
    })
    const notesGate = new Promise<Response>((resolve) => {
      releaseNotes = resolve
    })
    mockFetch(async (url: string) => {
      if (url === NOTES_URL) {
        return notesGate
      }
      if (url === PROGRESS_URL) {
        return progressGate
      }
      throw new Error(`unexpected URL ${url}`)
    })
    const { container } = renderPanel()

    expect(await screen.findByText('Your progress')).toBeInTheDocument()
    expect(container.querySelector('[aria-label="Loading progress"]')).toBeInTheDocument()
    expect(container.querySelector('[aria-label="Loading notes"]')).toBeInTheDocument()
    expect(screen.queryByText('No notes yet.')).not.toBeInTheDocument()

    releaseProgress(jsonResponse(200, progressFixture()))
    releaseNotes(jsonResponse(200, []))
    expect(await screen.findByText('No notes yet.')).toBeInTheDocument()
    expect(screen.getByText('Never attempted')).toBeInTheDocument()
  })

  it('surfaces a progress error and a notes error separately', async () => {
    mockFetch(async (url: string) => {
      if (url === NOTES_URL) {
        return problemResponse(500, 'Server Error', 'notes service unavailable')
      }
      if (url === PROGRESS_URL) {
        return problemResponse(500, 'Server Error', 'progress service unavailable')
      }
      throw new Error(`unexpected URL ${url}`)
    })
    renderPanel()

    expect(await screen.findByLabelText('Progress failed to load')).toBeInTheDocument()
    expect(screen.getByLabelText('Notes failed to load')).toBeInTheDocument()
  })
})
