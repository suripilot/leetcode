import { beforeEach, describe, expect, it } from 'vitest'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { KnowledgeChecks } from './KnowledgeChecks'
import twoSumContent from '../test/fixtures/twoSumContent.json'
import type { KnowledgeCheckContent } from '../api/types'

/**
 * Section I knowledge checks (P5-u2 deliverable 4, decision D6): radios per
 * question, client-side grading against `answerIndex`, authored feedback
 * after grading, selection-change invalidation, per-problem localStorage
 * persistence across remounts, per-problem isolation, reset, and graceful
 * handling of corrupt storage. ZERO server calls.
 */

const CHECKS: KnowledgeCheckContent[] = twoSumContent.knowledgeChecks

const STORAGE_KEY = 'leetcode150.knowledgeChecks:two-sum'

function renderChecks(slug = 'two-sum') {
  return render(<KnowledgeChecks slug={slug} checks={CHECKS} />)
}

function selectOption(user: ReturnType<typeof userEvent.setup>, question: string, label: string) {
  const group = screen.getByRole('radiogroup', { name: `Options for: ${question}` })
  return user.click(within(group).getByLabelText(label))
}

beforeEach(() => {
  window.localStorage.clear()
})

describe('KnowledgeChecks — grading', () => {
  it('disables every Check button until a selection exists, and starts unanswered', () => {
    renderChecks()

    const checkButton = screen.getByRole('button', {
      name: 'Check answer for: Why must the hashmap lookup happen before recording the current value?',
    })
    expect(checkButton).toBeDisabled()
    expect(
      screen.getByText('No answers recorded yet — grading happens in your browser (decision D6).'),
    ).toBeInTheDocument()
  })

  it('grades a correct selection: success alert with the authored feedback', async () => {
    const user = userEvent.setup()
    renderChecks()

    await selectOption(
      user,
      'Why must the hashmap lookup happen before recording the current value?',
      'So an element cannot be paired with itself',
    )
    await user.click(
      screen.getByRole('button', {
        name: 'Check answer for: Why must the hashmap lookup happen before recording the current value?',
      }),
    )

    expect(screen.getByLabelText('Correct')).toBeInTheDocument()
    expect(
      screen.getByText(
        'Recording first would let an element find its own value as the complement and pair with itself. Lookup first, record second.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByText('1 of 4 checks answered.')).toBeInTheDocument()
  })

  it('grades an incorrect selection: error alert, still showing the feedback', async () => {
    const user = userEvent.setup()
    renderChecks()

    await selectOption(
      user,
      'What is the time complexity of the one-pass hashmap approach?',
      'O(n log n)',
    )
    await user.click(
      screen.getByRole('button', {
        name: 'Check answer for: What is the time complexity of the one-pass hashmap approach?',
      }),
    )

    expect(screen.getByLabelText('Incorrect')).toBeInTheDocument()
    expect(
      screen.getByText(
        'One scan of n elements, each doing constant-time hashmap work: O(n) total.',
      ),
    ).toBeInTheDocument()
  })

  it('invalidates the stored grading when the selection changes (no stale feedback)', async () => {
    const user = userEvent.setup()
    renderChecks()

    const question = 'What does the hashmap approach trade for its linear time?'
    await selectOption(user, question, 'Up to n extra hashmap entries')
    await user.click(screen.getByRole('button', { name: `Check answer for: ${question}` }))
    expect(screen.getByLabelText('Correct')).toBeInTheDocument()

    // Change the answer: the alert must disappear until the next Check.
    await selectOption(user, question, 'It needs no extra memory')
    expect(screen.queryByLabelText('Correct')).not.toBeInTheDocument()
    expect(screen.queryByText(/O\(n\) space, in exchange for/)).not.toBeInTheDocument()
    expect(
      screen.getByText('No answers recorded yet — grading happens in your browser (decision D6).'),
    ).toBeInTheDocument()
  })
})

describe('KnowledgeChecks — persistence (D6, localStorage per problem)', () => {
  it('persists grading to localStorage keyed by the problem slug', async () => {
    const user = userEvent.setup()
    renderChecks()

    await selectOption(
      user,
      'For nums = [3, 3] with target 6, why is [0, 1] a valid answer?',
      'Two different positions hold equal values',
    )
    await user.click(
      screen.getByRole('button', {
        name: 'Check answer for: For nums = [3, 3] with target 6, why is [0, 1] a valid answer?',
      }),
    )

    const stored: unknown = JSON.parse(window.localStorage.getItem(STORAGE_KEY) ?? 'null')
    expect(stored).toEqual({
      'kc-4': { selected: 1, correct: true },
    })
  })

  it('restores selections and feedback on remount', async () => {
    const user = userEvent.setup()
    const first = renderChecks()

    const question = 'What does the hashmap approach trade for its linear time?'
    await selectOption(user, question, 'Up to n extra hashmap entries')
    await user.click(screen.getByRole('button', { name: `Check answer for: ${question}` }))
    first.unmount()

    renderChecks()
    // The restored selection is visible...
    const group = screen.getByRole('radiogroup', { name: `Options for: ${question}` })
    expect(within(group).getByLabelText('Up to n extra hashmap entries')).toBeChecked()
    // ...and so is the stored grading — without re-checking.
    expect(screen.getByLabelText('Correct')).toBeInTheDocument()
    expect(screen.getByText('1 of 4 checks answered.')).toBeInTheDocument()
  })

  it('keeps problems independent (two slugs, two storage keys)', async () => {
    const user = userEvent.setup()
    const twoSum = renderChecks()
    const question = 'Why must the hashmap lookup happen before recording the current value?'
    await selectOption(user, question, 'So an element cannot be paired with itself')
    await user.click(screen.getByRole('button', { name: `Check answer for: ${question}` }))
    expect(window.localStorage.getItem(STORAGE_KEY)).not.toBeNull()
    twoSum.unmount()

    // A different problem starts clean.
    renderChecks('3sum')
    expect(
      screen.getByText('No answers recorded yet — grading happens in your browser (decision D6).'),
    ).toBeInTheDocument()
    expect(screen.queryByLabelText('Correct')).not.toBeInTheDocument()
    expect(window.localStorage.getItem('leetcode150.knowledgeChecks:3sum')).toBeNull()
  })

  it('reset clears in-memory state, feedback and storage', async () => {
    const user = userEvent.setup()
    renderChecks()

    const question = 'Why must the hashmap lookup happen before recording the current value?'
    await selectOption(user, question, 'So an element cannot be paired with itself')
    await user.click(screen.getByRole('button', { name: `Check answer for: ${question}` }))
    expect(screen.getByLabelText('Correct')).toBeInTheDocument()
    expect(window.localStorage.getItem(STORAGE_KEY)).not.toBeNull()

    await user.click(screen.getByRole('button', { name: 'Reset knowledge checks' }))

    expect(screen.queryByLabelText('Correct')).not.toBeInTheDocument()
    expect(window.localStorage.getItem(STORAGE_KEY)).toBeNull()
    expect(
      screen.getByText('No answers recorded yet — grading happens in your browser (decision D6).'),
    ).toBeInTheDocument()
    expect(
      within(screen.getByRole('radiogroup', { name: `Options for: ${question}` })).getByLabelText(
        'So an element cannot be paired with itself',
      ),
    ).not.toBeChecked()
  })

  it('starts fresh (no crash) on corrupt stored JSON', () => {
    window.localStorage.setItem(STORAGE_KEY, '{"broken": true')
    renderChecks()

    expect(
      screen.getByText('No answers recorded yet — grading happens in your browser (decision D6).'),
    ).toBeInTheDocument()
    expect(
      screen.getByRole('radiogroup', {
        name: 'Options for: Why must the hashmap lookup happen before recording the current value?',
      }),
    ).toBeInTheDocument()
  })
})
