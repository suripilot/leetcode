import { lazy, Suspense, useEffect, useRef, useState } from 'react'
import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Paper,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Typography,
} from '@mui/material'
import { MAX_CODE_LENGTH } from '../api/execution'
import { useExecuteRunMutation, useSubmissionResult, useSubmitMutation } from '../api/queries'
import { ApiError } from '../api/errors'
import type { JudgingVerdict, SubmissionMode, SubmissionResultResponse } from '../api/types'
import { starterTemplateFor } from './starterTemplates'

/**
 * Section F — the Monaco workspace (P5-u3a deliverable 2): a Java editor with
 * debounced localStorage drafts (D8), Run (visible cases only) + Submit (full
 * judging) actions, verdict rendering, and a collapsible hints panel fed by
 * `content.explanation.hints`.
 *
 * S3: monaco itself is reached ONLY through the React.lazy import of
 * ./MonacoEditor below, so monaco-editor lands in its OWN async chunk; this
 * shell (buttons/panel/verdict rendering) rides in the initial chunk.
 * Judging contract: `class Solution` + camelCase-slug method; RUN and SUBMIT
 * both answer 202 `{submissionId, status: QUEUED}` and are polled to a
 * terminal status (~2.5 s cadence, ~120 s ceiling — see queries.ts).
 */

const MonacoEditor = lazy(() => import('./MonacoEditor'))

/** Drafts (D8): per-problem isolation via the slug in the key. */
const DRAFT_KEY_PREFIX = 'leetcode150.draft:'

/** Debounced autosave cadence (deliverable 2: ~500 ms). */
const AUTOSAVE_DEBOUNCE_MS = 500

function draftKey(slug: string): string {
  return DRAFT_KEY_PREFIX + slug
}

function loadDraft(slug: string): string | null {
  try {
    const stored = window.localStorage.getItem(draftKey(slug))
    return stored !== null && stored.length > 0 ? stored : null
  } catch {
    // Storage unavailable (private mode etc.): start from the template.
    return null
  }
}

function saveDraft(slug: string, code: string): void {
  try {
    window.localStorage.setItem(draftKey(slug), code)
  } catch {
    // Storage unavailable: the draft simply does not persist.
  }
}

function clearDraft(slug: string): void {
  try {
    window.localStorage.removeItem(draftKey(slug))
  } catch {
    // Storage unavailable: nothing to clear.
  }
}

const VERDICT_COLORS: Record<JudgingVerdict, 'success' | 'warning' | 'error'> = {
  ACCEPTED: 'success',
  WRONG_ANSWER: 'warning',
  COMPILE_ERROR: 'error',
  TIME_LIMIT_EXCEEDED: 'error',
  RUNTIME_ERROR: 'error',
}

const VERDICT_LABELS: Record<JudgingVerdict, string> = {
  ACCEPTED: 'Accepted',
  WRONG_ANSWER: 'Wrong answer',
  COMPILE_ERROR: 'Compile error',
  TIME_LIMIT_EXCEEDED: 'Time limit exceeded',
  RUNTIME_ERROR: 'Runtime error',
}

function errorText(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    return error.userMessage
  }
  return fallback
}

export interface WorkspaceSectionProps {
  problemId: string
  slug: string
  /** Section A hints — the workspace hints panel renders the same content. */
  hints: string[]
  /** Mode mapping: the hints panel renders at all (false in Interview/Challenge). */
  hintsVisible: boolean
  /** Mode mapping: the hints panel starts expanded. */
  hintsExpanded: boolean
}

export function WorkspaceSection({
  problemId,
  slug,
  hints,
  hintsVisible,
  hintsExpanded,
}: WorkspaceSectionProps) {
  // Drafts (D8): restore on mount (template when no draft exists yet).
  const [code, setCode] = useState<string>(() => loadDraft(slug) ?? starterTemplateFor(slug))
  const [hintsOpen, setHintsOpen] = useState<boolean>(hintsExpanded)
  // The in-flight leg (RUN or SUBMIT): drives polling + button disabling.
  const [leg, setLeg] = useState<{ mode: SubmissionMode; submissionId: string } | null>(null)

  const runMutation = useExecuteRunMutation(problemId)
  const submitMutation = useSubmitMutation(problemId)
  const result = useSubmissionResult(leg?.mode ?? null, leg?.submissionId ?? null)

  // Debounced autosave: one timer re-armed on every keystroke; the last
  // saved/restored content is tracked so mount and reset do not re-write.
  const lastSavedRef = useRef(code)
  const autosaveTimerRef = useRef<number | null>(null)
  useEffect(() => {
    if (autosaveTimerRef.current !== null) {
      window.clearTimeout(autosaveTimerRef.current)
      autosaveTimerRef.current = null
    }
    if (code === lastSavedRef.current) {
      return
    }
    autosaveTimerRef.current = window.setTimeout(() => {
      saveDraft(slug, code)
      lastSavedRef.current = code
    }, AUTOSAVE_DEBOUNCE_MS)
    return () => {
      if (autosaveTimerRef.current !== null) {
        window.clearTimeout(autosaveTimerRef.current)
        autosaveTimerRef.current = null
      }
    }
  }, [code, slug])

  const handleRun = (): void => {
    runMutation.mutate(code, {
      onSuccess: (accepted) => setLeg({ mode: 'RUN', submissionId: accepted.submissionId }),
    })
  }

  const handleSubmit = (): void => {
    submitMutation.mutate(code, {
      onSuccess: (accepted) => setLeg({ mode: 'SUBMIT', submissionId: accepted.submissionId }),
    })
  }

  const handleReset = (): void => {
    if (
      !window.confirm(
        'Reset the editor to the starter template? Your saved draft will be discarded.',
      )
    ) {
      return
    }
    if (autosaveTimerRef.current !== null) {
      window.clearTimeout(autosaveTimerRef.current)
      autosaveTimerRef.current = null
    }
    clearDraft(slug)
    const starter = starterTemplateFor(slug)
    lastSavedRef.current = starter
    setCode(starter)
  }

  const overLimit = code.length > MAX_CODE_LENGTH
  const postPending = runMutation.isPending || submitMutation.isPending
  const actionError = runMutation.error ?? submitMutation.error
  const pollError = leg !== null && result.isError ? result.error : null
  const data: SubmissionResultResponse | undefined = leg !== null ? result.data : undefined
  const terminal = data !== undefined && (data.status === 'COMPLETED' || data.status === 'FAILED')
  // In flight = the POST is pending, or a leg is polling without a verdict
  // (and without a polling error — then the user may retry immediately).
  const busy = postPending || (leg !== null && !terminal && pollError === null)
  const actionsDisabled = busy || overLimit

  const pendingText = postPending
    ? runMutation.isPending
      ? 'Running against the visible test cases…'
      : 'Judging your submission against the hidden test cases…'
    : data?.status === 'QUEUED'
      ? 'Queued for judging…'
      : data?.status === 'RUNNING'
        ? 'Running…'
        : leg?.mode === 'SUBMIT'
          ? 'Judging your submission against the hidden test cases…'
          : 'Running against the visible test cases…'

  return (
    <Box className="flex flex-col gap-3">
      {hintsVisible && (
        <Box className="flex flex-col gap-2">
          <Box>
            <Button
              onClick={() => setHintsOpen((current) => !current)}
              size="small"
              aria-expanded={hintsOpen}
              aria-label={hintsOpen ? 'Hide workspace hints' : 'Show workspace hints'}
            >
              {/* Visible text matches the accessible name (axe
                  label-content-name-mismatch). */}
              {hintsOpen ? 'Hide workspace hints' : 'Show workspace hints'}
            </Button>
          </Box>
          {hintsOpen && (
            <Box
              component="ol"
              aria-label="Workspace hints"
              className="ml-5 flex list-decimal flex-col gap-1"
            >
              {hints.map((hint, index) => (
                <Box component="li" key={index}>
                  {hint}
                </Box>
              ))}
            </Box>
          )}
        </Box>
      )}
      <Box className="overflow-hidden rounded" sx={{ border: 1, borderColor: 'divider' }}>
        <Suspense
          fallback={
            <Box className="flex items-center gap-2 p-4" aria-label="Loading editor">
              <CircularProgress size={20} />
              <Typography variant="body2">Loading editor…</Typography>
            </Box>
          }
        >
          <MonacoEditor value={code} onChange={setCode} />
        </Suspense>
      </Box>
      // Opaque paper bg + a stacking context: Monaco's absolutely-positioned // .lines-content
      (dark #1e1e1e, full code height) overflows the editor's // visible box and spatially covers
      this row; axe resolves the transparent // button text against that dark layer (color-contrast
      false positive — // the row really sits on the white Paper). Painting the row above Monaco //
      with an opaque bg makes axe (and the eye) see the true white backdrop.
      <Box
        className="flex flex-wrap items-center gap-2"
        sx={{ position: 'relative', zIndex: 1, bgcolor: 'background.paper' }}
      >
        <Button
          onClick={handleRun}
          variant="contained"
          disabled={actionsDisabled}
          aria-label="Run code"
        >
          Run
        </Button>
        <Button
          onClick={handleSubmit}
          variant="outlined"
          disabled={actionsDisabled}
          aria-label="Submit for judging"
        >
          Submit
        </Button>
        <Button onClick={handleReset} size="small" aria-label="Reset to starter">
          Reset to starter
        </Button>
        <Typography
          variant="caption"
          color={overLimit ? 'error' : 'text.secondary'}
          aria-label="Code length"
        >
          {`${code.length} / ${MAX_CODE_LENGTH} characters`}
        </Typography>
      </Box>
      {overLimit && (
        <Alert severity="error" aria-label="Code length limit exceeded">
          {`The code exceeds the ${MAX_CODE_LENGTH}-character limit by ${
            code.length - MAX_CODE_LENGTH
          } characters — shorten it before running or submitting.`}
        </Alert>
      )}
      {actionError !== null && (
        <Alert severity="error" aria-label="Code action failed">
          {errorText(actionError, 'The request could not be completed. Please try again.')}
        </Alert>
      )}
      {actionError === null && pollError !== null && (
        <Alert severity="error" aria-label="Result polling failed">
          {errorText(pollError, 'The result could not be loaded. Please try again.')}
        </Alert>
      )}
      {busy && (
        <Box className="flex items-center gap-2" role="status" aria-label="Judging">
          <CircularProgress size={20} />
          <Typography variant="body2">{pendingText}</Typography>
        </Box>
      )}
      {data !== undefined && data.status === 'FAILED' && (
        <Alert severity="error" aria-label="Judging infrastructure failure">
          {data.message ?? 'The judging infrastructure failed. Please try again.'}
        </Alert>
      )}
      {data !== undefined && data.status === 'COMPLETED' && data.verdict !== null && (
        <Box className="flex flex-col gap-3">
          <Box className="flex flex-wrap items-center gap-2">
            <Chip
              color={VERDICT_COLORS[data.verdict]}
              label={VERDICT_LABELS[data.verdict]}
              aria-label={`Verdict ${data.verdict}`}
            />
            {data.executionTimeMs !== null && (
              <Typography variant="body2" color="text.secondary">
                {`Time: ${data.executionTimeMs} ms`}
              </Typography>
            )}
          </Box>
          {data.visibleTests !== null && data.visibleTests.length > 0 && (
            <TableContainer component={Paper} variant="outlined">
              <Table size="small" aria-label="Visible test results">
                <TableHead>
                  <TableRow>
                    {['Case', 'Result', 'Actual output', 'Expected output'].map((header) => (
                      <TableCell key={header}>{header}</TableCell>
                    ))}
                  </TableRow>
                </TableHead>
                <TableBody>
                  {data.visibleTests.map((testRow) => (
                    <TableRow key={testRow.id}>
                      <TableCell>{testRow.id}</TableCell>
                      <TableCell>
                        <Chip
                          size="small"
                          color={testRow.passed ? 'success' : 'error'}
                          label={testRow.passed ? 'Pass' : 'Fail'}
                          aria-label={
                            testRow.passed
                              ? `Case ${testRow.id} passed`
                              : `Case ${testRow.id} failed`
                          }
                        />
                      </TableCell>
                      <TableCell>
                        <code>{JSON.stringify(testRow.actualOutput)}</code>
                      </TableCell>
                      <TableCell>
                        <code>{JSON.stringify(testRow.expectedOutput)}</code>
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          )}
        </Box>
      )}
    </Box>
  )
}
