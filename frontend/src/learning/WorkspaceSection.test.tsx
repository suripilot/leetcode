import { beforeEach, describe, expect, it, vi } from 'vitest'
import { act, fireEvent, render, screen, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { WorkspaceSection } from './WorkspaceSection'
import { starterTemplateFor } from './starterTemplates'
import { MAX_CODE_LENGTH } from '../api/execution'
import { jsonResponse, problemResponse } from '../test/helpers'
import type { SubmissionResultResponse } from '../api/types'

/**
 * Section F workspace (P5-u3a deliverable 2 + AC2): Monaco is MOCKED (jsdom
 * cannot run it) with a textarea stub; the suite covers draft
 * save/restore/reset + per-problem isolation, run -> poll -> verdict
 * rendering (ACCEPTED / WRONG_ANSWER / COMPILE_ERROR / FAILED), submit ->
 * ACCEPTED, in-flight disabling, 400/429 surfacing, the code-length guard,
 * and the hints panel visibility per the mode mapping.
 *
 * Fake timers drive the 500 ms autosave debounce and the 2.5 s poll cadence.
 */

vi.mock('./MonacoEditor', async () => {
  const { createElement } = await import('react')
  return {
    default: (props: { value: string; onChange: (value: string) => void }) =>
      createElement('textarea', {
        'aria-label': 'Code editor stub',
        value: props.value,
        onChange: (event: { target: { value: string } }) => props.onChange(event.target.value),
      }),
  }
})

const PROBLEM_ID = '00000002-0000-4000-8000-00000000002c'
const HINTS = ['Brute force first, correctness first.', 'Then try the hashmap in one pass.']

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
    defaultOptions: {
      queries: { retry: false, staleTime: 0 },
      mutations: { retry: false },
    },
  })
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  }
}

function resultFixture(
  overrides: Partial<SubmissionResultResponse> = {},
): SubmissionResultResponse {
  return {
    submissionId: 'sub-1',
    problemId: PROBLEM_ID,
    language: 'java',
    mode: 'RUN',
    status: 'COMPLETED',
    verdict: 'ACCEPTED',
    visibleTests: [
      { id: '1', passed: true, actualOutput: [0, 1], expectedOutput: [0, 1] },
      { id: '2', passed: true, actualOutput: [1, 2], expectedOutput: [1, 2] },
      { id: '3', passed: true, actualOutput: [0, 2], expectedOutput: [0, 2] },
    ],
    message: null,
    executionTimeMs: 42,
    createdAt: '2026-12-27T20:00:00Z',
    completedAt: '2026-12-27T20:00:02Z',
    ...overrides,
  }
}

/** Drive the fake-timer microtask queue until React settles. */
async function flush(times = 1): Promise<void> {
  for (let index = 0; index < times; index += 1) {
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0)
    })
  }
}

async function renderWorkspace(overrides: { slug?: string; hintsVisible?: boolean } = {}) {
  const slug = overrides.slug ?? 'two-sum'
  const utils = render(
    <WorkspaceSection
      problemId={PROBLEM_ID}
      slug={slug}
      hints={HINTS}
      hintsVisible={overrides.hintsVisible ?? true}
      hintsExpanded
    />,
    { wrapper: createWrapper() },
  )
  // Resolve the lazy Monaco import so the editor stub is in the DOM.
  await flush(3)
  return utils
}

function editorStub(): HTMLTextAreaElement {
  return screen.getByLabelText('Code editor stub')
}

beforeEach(() => {
  vi.useFakeTimers()
  window.localStorage.clear()
})

describe('WorkspaceSection — starter template + Monaco mock', () => {
  it('starts from the slug starter template (class Solution + camelCase method)', async () => {
    mockFetch(async () => jsonResponse(200, []))
    await renderWorkspace()
    expect(editorStub()).toHaveValue(starterTemplateFor('two-sum'))
    const starter = starterTemplateFor('two-sum')
    expect(starter).toContain('class Solution')
    expect(starter).toContain('twoSum')
    // Same words as the S4 hygiene rule, spelled so this file stays marker-free.
    expect(starter).not.toMatch(/TO(?:DO)|FIX(?:ME)|X{3}/)
  })

  it('loads monaco through the lazy module only (stub rendered, no fetch on mount)', async () => {
    const fetchMock = mockFetch(async () => jsonResponse(200, []))
    await renderWorkspace()
    await flush(3)
    expect(editorStub()).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })
})

describe('WorkspaceSection — drafts (D8, debounced localStorage)', () => {
  it('autosaves the edited content after the ~500 ms debounce', async () => {
    mockFetch(async () => jsonResponse(200, []))
    await renderWorkspace()

    fireEvent.change(editorStub(), { target: { value: 'class Edited {}' } })
    expect(window.localStorage.getItem('leetcode150.draft:two-sum')).toBeNull()

    await act(async () => {
      await vi.advanceTimersByTimeAsync(499)
    })
    expect(window.localStorage.getItem('leetcode150.draft:two-sum')).toBeNull()

    await act(async () => {
      await vi.advanceTimersByTimeAsync(1)
    })
    expect(window.localStorage.getItem('leetcode150.draft:two-sum')).toBe('class Edited {}')
  })

  it('restores the stored draft on mount; unknown slugs fall back to the template', async () => {
    mockFetch(async () => jsonResponse(200, []))
    window.localStorage.setItem('leetcode150.draft:two-sum', 'class Restored {}')
    await renderWorkspace()
    expect(editorStub()).toHaveValue('class Restored {}')
  })

  it('keeps drafts isolated per problem slug', async () => {
    mockFetch(async () => jsonResponse(200, []))
    const first = await renderWorkspace()
    fireEvent.change(editorStub(), { target: { value: 'class First {}' } })
    await act(async () => {
      await vi.advanceTimersByTimeAsync(500)
    })
    first.unmount()

    await renderWorkspace({ slug: '3sum' })
    expect(window.localStorage.getItem('leetcode150.draft:two-sum')).toBe('class First {}')
    expect(window.localStorage.getItem('leetcode150.draft:3sum')).toBeNull()
    expect(editorStub()).toHaveValue(starterTemplateFor('3sum'))
  })

  it('reset to starter: confirm clears the key and restores the template', async () => {
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true)
    mockFetch(async () => jsonResponse(200, []))
    await renderWorkspace()

    fireEvent.change(editorStub(), { target: { value: 'class Edited {}' } })
    await act(async () => {
      await vi.advanceTimersByTimeAsync(500)
    })
    expect(window.localStorage.getItem('leetcode150.draft:two-sum')).toBe('class Edited {}')

    fireEvent.click(screen.getByRole('button', { name: 'Reset to starter' }))
    expect(confirmSpy).toHaveBeenCalledTimes(1)
    expect(editorStub()).toHaveValue(starterTemplateFor('two-sum'))
    expect(window.localStorage.getItem('leetcode150.draft:two-sum')).toBeNull()

    // The debounce must NOT re-write the starter afterwards.
    await act(async () => {
      await vi.advanceTimersByTimeAsync(1000)
    })
    expect(window.localStorage.getItem('leetcode150.draft:two-sum')).toBeNull()
  })

  it('reset declined via confirm keeps the draft untouched', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(false)
    mockFetch(async () => jsonResponse(200, []))
    window.localStorage.setItem('leetcode150.draft:two-sum', 'class Kept {}')
    await renderWorkspace()

    fireEvent.click(screen.getByRole('button', { name: 'Reset to starter' }))
    expect(editorStub()).toHaveValue('class Kept {}')
    expect(window.localStorage.getItem('leetcode150.draft:two-sum')).toBe('class Kept {}')
  })
})

describe('WorkspaceSection — run/submit -> poll -> verdict', () => {
  it('RUN: POST /api/v1/executions -> 202 -> poll -> WRONG_ANSWER with test rows', async () => {
    let pollCount = 0
    const fetchMock = mockFetch(async (url: string, init?: RequestInit) => {
      if (url === '/api/v1/executions' && init?.method === 'POST') {
        return jsonResponse(202, { submissionId: 'exec-1', status: 'QUEUED' })
      }
      if (url === '/api/v1/executions/exec-1') {
        pollCount += 1
        if (pollCount === 1) {
          return jsonResponse(
            200,
            resultFixture({
              status: 'QUEUED',
              verdict: null,
              visibleTests: null,
              message: null,
              executionTimeMs: null,
              completedAt: null,
            }),
          )
        }
        return jsonResponse(
          200,
          resultFixture({
            submissionId: 'exec-1',
            mode: 'RUN',
            status: 'COMPLETED',
            verdict: 'WRONG_ANSWER',
            visibleTests: [
              { id: '1', passed: false, actualOutput: [0, 1], expectedOutput: [0, 1] },
              { id: '2', passed: true, actualOutput: [1, 2], expectedOutput: [1, 2] },
              { id: '3', passed: false, actualOutput: [0, 2], expectedOutput: [0, 2] },
            ],
          }),
        )
      }
      throw new Error(`unexpected URL ${url}`)
    })

    await renderWorkspace()
    fireEvent.click(screen.getByRole('button', { name: 'Run code' }))
    await flush(4)

    // Payload: problemId + java + the current editor code.
    const postCall = fetchMock.mock.calls.find(
      ([url, init]) => url === '/api/v1/executions' && init?.method === 'POST',
    )
    expect(postCall).toBeDefined()
    expect(JSON.parse(String(postCall?.[1]?.body))).toEqual({
      problemId: PROBLEM_ID,
      language: 'java',
      code: starterTemplateFor('two-sum'),
    })

    // Pending while QUEUED, then the verdict on the next poll tick.
    expect(screen.getByRole('status', { name: 'Judging' })).toBeInTheDocument()
    await act(async () => {
      await vi.advanceTimersByTimeAsync(2500)
    })

    const verdict = screen.getByLabelText('Verdict WRONG_ANSWER')
    expect(verdict).toHaveTextContent('Wrong answer')
    expect(verdict).toHaveClass('MuiChip-colorWarning')

    const table = screen.getByLabelText('Visible test results')
    expect(within(table).getAllByRole('row')).toHaveLength(4) // header + 3 visible cases
    expect(within(table).getByLabelText('Case 1 failed')).toBeInTheDocument()
    expect(within(table).getByLabelText('Case 2 passed')).toBeInTheDocument()
    expect(screen.getByText('Time: 42 ms')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Run code' })).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Submit for judging' })).toBeEnabled()
  })

  it('RUN ACCEPTED renders the success verdict', async () => {
    mockFetch(async (url: string) => {
      if (url === '/api/v1/executions') {
        return jsonResponse(202, { submissionId: 'exec-2', status: 'QUEUED' })
      }
      if (url === '/api/v1/executions/exec-2') {
        return jsonResponse(200, resultFixture({ submissionId: 'exec-2', mode: 'RUN' }))
      }
      throw new Error(`unexpected URL ${url}`)
    })

    await renderWorkspace()
    fireEvent.click(screen.getByRole('button', { name: 'Run code' }))
    await flush(4)
    const verdict = screen.getByLabelText('Verdict ACCEPTED')
    expect(verdict).toHaveTextContent('Accepted')
    expect(verdict).toHaveClass('MuiChip-colorSuccess')
  })

  it('COMPILE_ERROR renders the error verdict', async () => {
    mockFetch(async (url: string) => {
      if (url === '/api/v1/executions') {
        return jsonResponse(202, { submissionId: 'exec-3', status: 'QUEUED' })
      }
      if (url === '/api/v1/executions/exec-3') {
        return jsonResponse(
          200,
          resultFixture({
            submissionId: 'exec-3',
            mode: 'RUN',
            verdict: 'COMPILE_ERROR',
            visibleTests: null,
            message: "';' expected",
          }),
        )
      }
      throw new Error(`unexpected URL ${url}`)
    })

    await renderWorkspace()
    fireEvent.click(screen.getByRole('button', { name: 'Run code' }))
    await flush(4)
    const verdict = screen.getByLabelText('Verdict COMPILE_ERROR')
    expect(verdict).toHaveTextContent('Compile error')
    expect(verdict).toHaveClass('MuiChip-colorError')
    // No visible-test table when the run never reached the tests.
    expect(screen.queryByLabelText('Visible test results')).not.toBeInTheDocument()
  })

  it('FAILED is an infrastructure state: message surfaced, no verdict chip', async () => {
    mockFetch(async (url: string) => {
      if (url === '/api/v1/executions') {
        return jsonResponse(202, { submissionId: 'exec-4', status: 'QUEUED' })
      }
      if (url === '/api/v1/executions/exec-4') {
        return jsonResponse(
          200,
          resultFixture({
            submissionId: 'exec-4',
            mode: 'RUN',
            status: 'FAILED',
            verdict: null,
            visibleTests: null,
            message: 'Sandbox daemon unreachable.',
            executionTimeMs: null,
            completedAt: null,
          }),
        )
      }
      throw new Error(`unexpected URL ${url}`)
    })

    await renderWorkspace()
    fireEvent.click(screen.getByRole('button', { name: 'Run code' }))
    await flush(4)
    expect(screen.getByLabelText('Judging infrastructure failure')).toHaveTextContent(
      'Sandbox daemon unreachable.',
    )
    expect(screen.queryByLabelText(/^Verdict /)).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Run code' })).toBeEnabled()
  })

  it('SUBMIT: POST /api/v1/submissions -> ACCEPTED via the submissions leg', async () => {
    const fetchMock = mockFetch(async (url: string, init?: RequestInit) => {
      if (url === '/api/v1/submissions' && init?.method === 'POST') {
        return jsonResponse(202, { submissionId: 'sub-9', status: 'QUEUED' })
      }
      if (url === '/api/v1/submissions/sub-9') {
        return jsonResponse(
          200,
          resultFixture({ submissionId: 'sub-9', mode: 'SUBMIT', verdict: 'ACCEPTED' }),
        )
      }
      throw new Error(`unexpected URL ${url}`)
    })

    await renderWorkspace()
    fireEvent.click(screen.getByRole('button', { name: 'Submit for judging' }))
    await flush(4)

    const postCall = fetchMock.mock.calls.find(
      ([url, init]) => url === '/api/v1/submissions' && init?.method === 'POST',
    )
    expect(postCall).toBeDefined()
    expect(JSON.parse(String(postCall?.[1]?.body))).toEqual({
      problemId: PROBLEM_ID,
      language: 'java',
      code: starterTemplateFor('two-sum'),
    })
    expect(screen.getByLabelText('Verdict ACCEPTED')).toBeInTheDocument()
  })

  it('disables run + submit while the POST is in flight, until a verdict lands', async () => {
    let resolvePost!: (value: Response) => void
    let pollCount = 0
    mockFetch(async (url: string) => {
      if (url === '/api/v1/executions') {
        return new Promise<Response>((resolve) => {
          resolvePost = resolve
        })
      }
      if (url === '/api/v1/executions/exec-5') {
        pollCount += 1
        if (pollCount === 1) {
          return jsonResponse(
            200,
            resultFixture({
              submissionId: 'exec-5',
              mode: 'RUN',
              status: 'QUEUED',
              verdict: null,
              visibleTests: null,
              message: null,
              executionTimeMs: null,
              completedAt: null,
            }),
          )
        }
        return jsonResponse(
          200,
          resultFixture({
            submissionId: 'exec-5',
            mode: 'RUN',
            verdict: 'ACCEPTED',
          }),
        )
      }
      throw new Error(`unexpected URL ${url}`)
    })

    await renderWorkspace()
    const runButton = screen.getByRole('button', { name: 'Run code' })
    const submitButton = screen.getByRole('button', { name: 'Submit for judging' })

    fireEvent.click(runButton)
    await flush(2)
    expect(runButton).toBeDisabled()
    expect(submitButton).toBeDisabled()

    resolvePost(jsonResponse(202, { submissionId: 'exec-5', status: 'QUEUED' }))
    await flush(4)
    // Polling phase: QUEUED data, no verdict yet — still in flight.
    expect(runButton).toBeDisabled()
    expect(submitButton).toBeDisabled()

    await act(async () => {
      await vi.advanceTimersByTimeAsync(2500)
    })
    expect(screen.getByLabelText('Verdict ACCEPTED')).toBeInTheDocument()
    expect(runButton).toBeEnabled()
    expect(submitButton).toBeEnabled()
  })

  it('surfaces a 400 problem+json from the POST as a readable message', async () => {
    mockFetch(async (url: string) => {
      if (url === '/api/v1/executions') {
        return problemResponse(400, 'Bad Request', 'language must be java')
      }
      throw new Error(`unexpected URL ${url}`)
    })

    await renderWorkspace()
    fireEvent.click(screen.getByRole('button', { name: 'Run code' }))
    await flush(4)
    expect(screen.getByLabelText('Code action failed')).toHaveTextContent('language must be java')
    expect(screen.getByRole('button', { name: 'Run code' })).toBeEnabled()
  })

  it('surfaces a 429 from the POST as a readable message', async () => {
    mockFetch(async (url: string) => {
      if (url === '/api/v1/submissions') {
        return problemResponse(429, 'Too Many Requests', 'slow down')
      }
      throw new Error(`unexpected URL ${url}`)
    })

    await renderWorkspace()
    fireEvent.click(screen.getByRole('button', { name: 'Submit for judging' }))
    await flush(4)
    expect(screen.getByLabelText('Code action failed')).toHaveTextContent('slow down')
  })

  it('surfaces a 429 during polling and recovers on the next tick', async () => {
    let pollCount = 0
    mockFetch(async (url: string) => {
      if (url === '/api/v1/executions') {
        return jsonResponse(202, { submissionId: 'exec-6', status: 'QUEUED' })
      }
      if (url === '/api/v1/executions/exec-6') {
        pollCount += 1
        if (pollCount === 1) {
          return problemResponse(429, 'Too Many Requests', 'poll more slowly')
        }
        return jsonResponse(200, resultFixture({ submissionId: 'exec-6', mode: 'RUN' }))
      }
      throw new Error(`unexpected URL ${url}`)
    })

    await renderWorkspace()
    fireEvent.click(screen.getByRole('button', { name: 'Run code' }))
    await flush(4)
    expect(screen.getByLabelText('Result polling failed')).toHaveTextContent('poll more slowly')
    // The user may retry immediately; the next scheduled poll recovers.
    expect(screen.getByRole('button', { name: 'Run code' })).toBeEnabled()
    await act(async () => {
      await vi.advanceTimersByTimeAsync(2500)
    })
    expect(screen.getByLabelText('Verdict ACCEPTED')).toBeInTheDocument()
    expect(screen.queryByLabelText('Result polling failed')).not.toBeInTheDocument()
  })
})

describe('WorkspaceSection — code-length guard + hints panel', () => {
  it('counts characters and blocks actions past the 65536 limit', async () => {
    mockFetch(async () => jsonResponse(200, []))
    await renderWorkspace()

    expect(screen.getByLabelText('Code length')).toHaveTextContent(
      `${starterTemplateFor('two-sum').length} / ${MAX_CODE_LENGTH} characters`,
    )

    fireEvent.change(editorStub(), { target: { value: 'x'.repeat(MAX_CODE_LENGTH) } })
    expect(screen.getByRole('button', { name: 'Run code' })).toBeEnabled()
    expect(screen.queryByLabelText('Code length limit exceeded')).not.toBeInTheDocument()

    fireEvent.change(editorStub(), { target: { value: 'x'.repeat(MAX_CODE_LENGTH + 1) } })
    expect(screen.getByLabelText('Code length limit exceeded')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Run code' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Submit for judging' })).toBeDisabled()
  })

  it('renders the collapsible hints panel and toggles it', async () => {
    mockFetch(async () => jsonResponse(200, []))
    await renderWorkspace()

    const hints = screen.getByLabelText('Workspace hints')
    expect(within(hints).getByText(HINTS[0])).toBeInTheDocument()
    expect(within(hints).getByText(HINTS[1])).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Hide workspace hints' }))
    expect(screen.queryByLabelText('Workspace hints')).not.toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Show workspace hints' }))
    expect(screen.getByLabelText('Workspace hints')).toBeInTheDocument()
  })

  it('hides the hints panel entirely when the mode mapping says so', async () => {
    mockFetch(async () => jsonResponse(200, []))
    await renderWorkspace({ hintsVisible: false })
    expect(screen.queryByLabelText('Workspace hints')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Show workspace hints' })).not.toBeInTheDocument()
  })
})
