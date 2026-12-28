import { useMemo, useState } from 'react'
import {
  Alert,
  Box,
  Button,
  Chip,
  Container,
  Paper,
  Skeleton,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  Typography,
} from '@mui/material'
import { Link as RouterLink } from 'react-router'
import { ApiError } from '../api/errors'
import {
  useProblemProgress,
  useProblems,
  useProgressSummary,
  useSubmissionHistory,
} from '../api/queries'
import { DIFFICULTY_CHIP_COLOR, DIFFICULTY_LABEL } from '../app/difficulty'
import { formatTimestamp, relativeTime } from '../app/time'
import { useAuth } from '../auth/useAuth'
import type {
  JudgingVerdict,
  ProblemSummary,
  ProgressSummary,
  SubmissionResultResponse,
  SubmissionStatus,
} from '../api/types'

/**
 * The authenticated dashboard (P5-u3b deliverable 2): summary cards from
 * `useProgressSummary` (zeros + null render sensibly for a fresh user), a
 * Two Sum state card (id resolved from the catalog by slug — never hardcoded)
 * with a link to `/learn/two-sum`, and the paginated submission history
 * (mode + verdict badges, catalog-mapped problem titles, relative time,
 * empty/loading/error states). One-shot full-catalog fetch (`size=150`)
 * powers the id -> {title, slug, difficulty} map for the history rows.
 */

/** Server page size for the history list (bound: 1-100, default 20). */
const HISTORY_PAGE_SIZE = 20

const VERDICT_LABEL: Record<JudgingVerdict, string> = {
  ACCEPTED: 'Accepted',
  WRONG_ANSWER: 'Wrong Answer',
  COMPILE_ERROR: 'Compile Error',
  TIME_LIMIT_EXCEEDED: 'Time Limit Exceeded',
  RUNTIME_ERROR: 'Runtime Error',
}

const STATUS_LABEL: Record<SubmissionStatus, string> = {
  QUEUED: 'Queued',
  RUNNING: 'Running',
  COMPLETED: 'Completed',
  FAILED: 'Failed',
}

function errorText(error: unknown): string {
  if (error instanceof ApiError) {
    return error.userMessage
  }
  return 'The request could not be completed. Please try again.'
}

function SummaryCard({ label, value }: { label: string; value: string }) {
  return (
    <Paper variant="outlined" className="flex min-w-[150px] flex-1 flex-col gap-1 p-4">
      <Typography variant="overline" color="text.secondary">
        {label}
      </Typography>
      <Typography variant="h5" sx={{ fontWeight: 700 }}>
        {value}
      </Typography>
    </Paper>
  )
}

function SummaryCards({ summary }: { summary: ProgressSummary }) {
  return (
    <Box className="flex flex-wrap gap-3" aria-label="Progress summary">
      <SummaryCard label="Solved" value={String(summary.solvedCount)} />
      <SummaryCard label="Attempted" value={String(summary.attemptedCount)} />
      <SummaryCard label="Current streak" value={String(summary.currentStreak)} />
      <SummaryCard label="Longest streak" value={String(summary.longestStreak)} />
      <SummaryCard label="Last active" value={summary.lastActiveDate ?? 'No activity yet'} />
    </Box>
  )
}

/** Two Sum state card — mounts only once the catalog resolved the id. */
function TwoSumStateCard({ problem }: { problem: ProblemSummary }) {
  const progress = useProblemProgress(problem.id)
  return (
    <Paper variant="outlined" className="flex flex-col gap-2 p-4" aria-label="Two Sum progress">
      <Box className="flex flex-wrap items-center gap-2">
        <Typography variant="h6" sx={{ fontWeight: 700 }}>
          Two Sum
        </Typography>
        <Chip
          size="small"
          color={DIFFICULTY_CHIP_COLOR[problem.difficulty]}
          label={DIFFICULTY_LABEL[problem.difficulty]}
        />
        <Box className="ml-auto">
          <Button component={RouterLink} to="/learn/two-sum" size="small">
            Open the workspace
          </Button>
        </Box>
      </Box>
      {progress.isPending ? (
        <Skeleton aria-label="Loading Two Sum progress" />
      ) : progress.isError ? (
        <Alert severity="error" aria-label="Two Sum progress failed to load">
          {errorText(progress.error)}
        </Alert>
      ) : progress.data !== undefined ? (
        <>
          <Box>
            {progress.data.status === 'SOLVED' ? (
              <Chip label="Solved" color="success" size="small" />
            ) : progress.data.status === 'ATTEMPTED' ? (
              <Chip label="Attempted" color="warning" size="small" />
            ) : (
              <Chip label="Never attempted" variant="outlined" size="small" />
            )}
          </Box>
          <Typography variant="body2" color="text.secondary">
            {`Attempts: ${String(progress.data.attempts)} · Accepted submissions: ${String(progress.data.acceptedCount)}`}
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {`Solved: ${formatTimestamp(progress.data.solvedAt)}`}
          </Typography>
        </>
      ) : null}
    </Paper>
  )
}

function verdictCell(entry: SubmissionResultResponse) {
  if (entry.status === 'FAILED') {
    return (
      <Box className="flex flex-col gap-1">
        <Chip label={STATUS_LABEL.FAILED} color="warning" size="small" />
        {entry.message !== null && (
          <Typography variant="caption" color="text.secondary">
            {entry.message}
          </Typography>
        )}
      </Box>
    )
  }
  if (entry.status === 'QUEUED' || entry.status === 'RUNNING') {
    return <Chip label={STATUS_LABEL[entry.status]} variant="outlined" size="small" />
  }
  if (entry.verdict === null) {
    return <Chip label={STATUS_LABEL[entry.status]} variant="outlined" size="small" />
  }
  return (
    <Chip
      label={VERDICT_LABEL[entry.verdict]}
      color={entry.verdict === 'ACCEPTED' ? 'success' : 'error'}
      size="small"
    />
  )
}

function SubmissionHistory({ problemMap }: { problemMap: Map<string, ProblemSummary> }) {
  const [page, setPage] = useState(0)
  const history = useSubmissionHistory({ page, size: HISTORY_PAGE_SIZE })

  if (history.isPending) {
    return (
      <Box className="flex flex-col gap-2" aria-label="Loading submission history">
        <Skeleton />
        <Skeleton />
        <Skeleton />
      </Box>
    )
  }

  if (history.isError) {
    return (
      <Alert severity="error" aria-label="Submission history failed to load">
        {errorText(history.error)}
      </Alert>
    )
  }

  const data = history.data
  if (data === undefined) {
    return null
  }

  return (
    <Box className="flex flex-col gap-3">
      {data.content.length === 0 ? (
        <Box className="flex flex-col gap-2">
          <Typography variant="body2" color="text.secondary">
            No submissions yet.
          </Typography>
          <Box>
            <Button component={RouterLink} to="/problems" size="small" variant="outlined">
              Browse the catalog
            </Button>
          </Box>
        </Box>
      ) : (
        <Table size="small" aria-label="Submission history">
          <TableHead>
            <TableRow>
              <TableCell>When</TableCell>
              <TableCell>Problem</TableCell>
              <TableCell>Mode</TableCell>
              <TableCell>Result</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {data.content.map((entry) => {
              const problem = problemMap.get(entry.problemId)
              return (
                <TableRow key={entry.submissionId}>
                  <TableCell>
                    <Typography variant="body2">{relativeTime(entry.createdAt)}</Typography>
                  </TableCell>
                  <TableCell>
                    {problem !== undefined ? (
                      <Box className="flex flex-wrap items-center gap-2">
                        <Typography
                          component={RouterLink}
                          to={`/learn/${problem.slug}`}
                          variant="body2"
                          className="text-inherit"
                        >
                          {problem.title}
                        </Typography>
                        <Chip
                          size="small"
                          color={DIFFICULTY_CHIP_COLOR[problem.difficulty]}
                          label={DIFFICULTY_LABEL[problem.difficulty]}
                        />
                      </Box>
                    ) : (
                      <Typography variant="body2" color="text.secondary">
                        Unknown problem
                      </Typography>
                    )}
                  </TableCell>
                  <TableCell>
                    <Chip
                      label={entry.mode}
                      size="small"
                      color={entry.mode === 'SUBMIT' ? 'primary' : 'default'}
                      variant={entry.mode === 'SUBMIT' ? 'filled' : 'outlined'}
                    />
                  </TableCell>
                  <TableCell>{verdictCell(entry)}</TableCell>
                </TableRow>
              )
            })}
          </TableBody>
        </Table>
      )}

      <Box className="flex items-center gap-3">
        <Button
          size="small"
          disabled={page === 0}
          onClick={() => setPage((current) => Math.max(0, current - 1))}
        >
          Previous
        </Button>
        <Typography variant="body2" color="text.secondary">
          {`Page ${String(data.page + 1)} of ${String(Math.max(data.totalPages, 1))} · ${String(data.totalElements)} total`}
        </Typography>
        <Button
          size="small"
          disabled={data.page >= data.totalPages - 1}
          onClick={() => setPage((current) => current + 1)}
        >
          Next
        </Button>
      </Box>
    </Box>
  )
}

export default function DashboardPage() {
  const { user } = useAuth()
  const summary = useProgressSummary()
  const catalog = useProblems({ size: 150 })

  // One-shot id -> {title, slug, difficulty} map for the history rows + the
  // slug-resolved Two Sum id (never a hardcoded UUID).
  const problemMap = useMemo(() => {
    const map = new Map<string, ProblemSummary>()
    for (const problem of catalog.data?.content ?? []) {
      map.set(problem.id, problem)
    }
    return map
  }, [catalog.data])
  const twoSum = catalog.data?.content.find((problem) => problem.slug === 'two-sum')

  return (
    <Container maxWidth="md" className="flex flex-col gap-6 px-4 py-12">
      <Box className="flex flex-col gap-2">
        <Typography variant="h4" component="h1" sx={{ fontWeight: 700 }}>
          Your dashboard
        </Typography>
        <Typography color="text.secondary" className="mt-1">
          Welcome back{nameForGreeting(user?.displayName)} — you are signed in as{' '}
          <strong>{user?.email}</strong>.
        </Typography>
        <Box className="mt-2 flex flex-wrap gap-2">
          {(user?.roles ?? []).map((role) => (
            <Chip key={role} label={role} size="small" color="primary" variant="outlined" />
          ))}
        </Box>
      </Box>

      {/* --- Summary cards ---------------------------------------------------- */}
      <section aria-label="Summary" className="flex flex-col gap-3">
        {summary.isPending ? (
          <Box className="flex flex-wrap gap-3" aria-label="Loading progress summary">
            <Skeleton width={150} height={80} />
            <Skeleton width={150} height={80} />
            <Skeleton width={150} height={80} />
          </Box>
        ) : summary.isError ? (
          <Alert severity="error" aria-label="Progress summary failed to load">
            {errorText(summary.error)}
          </Alert>
        ) : summary.data !== undefined ? (
          <SummaryCards summary={summary.data} />
        ) : null}
      </section>

      {/* --- Two Sum state card ----------------------------------------------- */}
      <section aria-label="Two Sum" className="flex flex-col gap-3">
        <Typography variant="h5" component="h2" sx={{ fontWeight: 700 }}>
          Two Sum
        </Typography>
        {catalog.isPending ? (
          <Skeleton aria-label="Loading catalog" />
        ) : catalog.isError ? (
          <Alert severity="error" aria-label="Catalog failed to load">
            {errorText(catalog.error)}
          </Alert>
        ) : twoSum !== undefined ? (
          <TwoSumStateCard problem={twoSum} />
        ) : (
          <Alert severity="info" aria-label="Two Sum not in catalog">
            Two Sum is not in the catalog right now.
          </Alert>
        )}
      </section>

      {/* --- Submission history ------------------------------------------------ */}
      <section aria-label="Submissions" className="flex flex-col gap-3">
        <Typography variant="h5" component="h2" sx={{ fontWeight: 700 }}>
          Submission history
        </Typography>
        {catalog.isPending || catalog.isError ? (
          <Typography variant="body2" color="text.secondary">
            Problem titles resolve with the catalog.
          </Typography>
        ) : (
          <SubmissionHistory problemMap={problemMap} />
        )}
      </section>
    </Container>
  )
}

function nameForGreeting(displayName: string | undefined): string {
  return displayName === undefined || displayName.length === 0 ? '' : `, ${displayName}`
}
