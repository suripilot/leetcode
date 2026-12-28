import { useState } from 'react'
import { Alert, Box, Button, FormControlLabel, Radio, RadioGroup, Typography } from '@mui/material'
import type { KnowledgeCheckContent } from '../api/types'

/**
 * Section I — knowledge checks (decision D6): radios per question, a check
 * button that grades client-side against `answerIndex`, the authored
 * `feedback` shown after grading, per-problem persistence of choice +
 * correctness in localStorage, and a reset button. ZERO server calls —
 * server-side progress tracking is an explicit follow-up, not this unit.
 *
 * Changing a selection invalidates that check's stored grading (the alert
 * disappears until the next Check), so the radios never show a stale result.
 */

const STORAGE_KEY_PREFIX = 'leetcode150.knowledgeChecks:'

interface StoredCheckState {
  selected: number
  correct: boolean
}

type StoredChecks = Record<string, StoredCheckState>

function storageKey(slug: string): string {
  return `${STORAGE_KEY_PREFIX}${slug}`
}

function loadStoredChecks(slug: string): StoredChecks {
  try {
    const raw = window.localStorage.getItem(storageKey(slug))
    if (raw === null) {
      return {}
    }
    const parsed: unknown = JSON.parse(raw)
    if (typeof parsed !== 'object' || parsed === null) {
      return {}
    }
    return parsed as StoredChecks
  } catch {
    // Corrupt or unavailable storage: start fresh rather than crash.
    return {}
  }
}

function persistChecks(slug: string, checks: StoredChecks): void {
  try {
    window.localStorage.setItem(storageKey(slug), JSON.stringify(checks))
  } catch {
    // Storage unavailable: grading still works for this session.
  }
}

function selectionsFromStored(stored: StoredChecks): Record<string, number> {
  const seeded: Record<string, number> = {}
  for (const [checkId, state] of Object.entries(stored)) {
    seeded[checkId] = state.selected
  }
  return seeded
}

export interface KnowledgeChecksProps {
  slug: string
  checks: KnowledgeCheckContent[]
}

export function KnowledgeChecks({ slug, checks }: KnowledgeChecksProps) {
  const [answers, setAnswers] = useState<StoredChecks>(() => loadStoredChecks(slug))
  const [selections, setSelections] = useState<Record<string, number>>(() =>
    selectionsFromStored(loadStoredChecks(slug)),
  )

  const gradeCheck = (check: KnowledgeCheckContent): void => {
    const selected = selections[check.id]
    if (selected === undefined) {
      return
    }
    const next: StoredChecks = {
      ...answers,
      [check.id]: { selected, correct: selected === check.answerIndex },
    }
    setAnswers(next)
    persistChecks(slug, next)
  }

  const selectOption = (check: KnowledgeCheckContent, index: number): void => {
    setSelections((current) => ({ ...current, [check.id]: index }))
    if (check.id in answers) {
      const next = { ...answers }
      delete next[check.id]
      setAnswers(next)
      persistChecks(slug, next)
    }
  }

  const resetAll = (): void => {
    setAnswers({})
    setSelections({})
    try {
      window.localStorage.removeItem(storageKey(slug))
    } catch {
      // Storage unavailable: the in-memory reset already happened.
    }
  }

  const answeredCount = Object.keys(answers).length

  return (
    <Box className="flex flex-col gap-4" aria-label="Knowledge checks">
      {checks.map((check) => {
        const stored = answers[check.id]
        const selected = selections[check.id]
        return (
          <Box
            key={check.id}
            component="fieldset"
            className="flex flex-col gap-2"
            sx={{ border: 'none', margin: 0, padding: 0 }}
          >
            <Typography component="legend" sx={{ fontWeight: 700 }}>
              {check.question}
            </Typography>
            <RadioGroup
              value={selected === undefined ? '' : String(selected)}
              onChange={(event) => selectOption(check, Number(event.target.value))}
              aria-label={`Options for: ${check.question}`}
            >
              {check.options.map((option, index) => (
                <FormControlLabel
                  key={option}
                  value={String(index)}
                  control={<Radio />}
                  label={option}
                />
              ))}
            </RadioGroup>
            <Box>
              <Button
                onClick={() => gradeCheck(check)}
                disabled={selected === undefined}
                aria-label={`Check answer for: ${check.question}`}
              >
                Check answer
              </Button>
            </Box>
            {stored !== undefined && (
              <Alert
                severity={stored.correct ? 'success' : 'error'}
                aria-label={stored.correct ? 'Correct' : 'Incorrect'}
              >
                <Typography component="span" sx={{ fontWeight: 700 }}>
                  {stored.correct ? 'Correct.' : 'Not quite.'}
                </Typography>{' '}
                {check.feedback}
              </Alert>
            )}
          </Box>
        )
      })}
      <Box>
        <Button onClick={resetAll} aria-label="Reset knowledge checks">
          Reset
        </Button>
        <Typography variant="caption" color="text.secondary" className="ml-2">
          {answeredCount === 0
            ? 'No answers recorded yet — grading happens in your browser (decision D6).'
            : `${answeredCount} of ${checks.length} checks answered.`}
        </Typography>
      </Box>
    </Box>
  )
}
