import { useState } from 'react'
import {
  Alert,
  Box,
  Button,
  Chip,
  Container,
  Paper,
  Skeleton,
  ToggleButton,
  ToggleButtonGroup,
  Typography,
} from '@mui/material'
import { Link as RouterLink } from 'react-router'
import { ApiError } from '../api/errors'
import { useCategories, useProblems } from '../api/queries'
import { DIFFICULTY_CHIP_COLOR, DIFFICULTY_LABEL } from '../app/difficulty'
import type { ProblemDifficulty } from '../api/types'

/**
 * The roadmap / catalog page (`/problems`, P5-u2 deliverable 3): category
 * chips with problemCounts, an All/Easy/Medium/Hard difficulty filter,
 * envelope-driven pagination (`page`, `totalPages` — the learning service
 * returns a FLAT envelope, not Spring Page), problem rows (position, title,
 * color-coded difficulty chip, link to `/learn/:slug`), loading skeletons,
 * an error state and an empty-results state. Filters compose into query
 * state; every filter change resets to page 0.
 */

/** Server default page size (max 150); 150 problems fit in 3 pages. */
const PAGE_SIZE = 50

type DifficultyFilter = ProblemDifficulty | 'ALL'

const DIFFICULTY_FILTERS: Array<{ value: DifficultyFilter; label: string }> = [
  { value: 'ALL', label: 'All' },
  { value: 'EASY', label: 'Easy' },
  { value: 'MEDIUM', label: 'Medium' },
  { value: 'HARD', label: 'Hard' },
]

function errorText(error: unknown): string {
  if (error instanceof ApiError) {
    return error.userMessage
  }
  return 'The problem catalog could not be loaded. Please try again.'
}

export default function ProblemsPage() {
  const [categorySlug, setCategorySlug] = useState<string | null>(null)
  const [difficulty, setDifficulty] = useState<DifficultyFilter>('ALL')
  const [page, setPage] = useState(0)

  const categories = useCategories()
  const problems = useProblems({
    categorySlug: categorySlug ?? undefined,
    difficulty: difficulty === 'ALL' ? undefined : difficulty,
    page,
    size: PAGE_SIZE,
  })

  const handleCategory = (slug: string | null): void => {
    setCategorySlug(slug)
    setPage(0)
  }

  const handleDifficulty = (next: DifficultyFilter): void => {
    setDifficulty(next)
    setPage(0)
  }

  const data = problems.data
  const totalPages = data?.totalPages ?? 0

  return (
    <Container maxWidth="lg" className="flex flex-col gap-4 py-6">
      <Typography variant="h4" component="h1">
        Problem catalog
      </Typography>
      <Typography color="text.secondary">
        The 150-problem roadmap: pick a category, filter by difficulty, and open any problem to
        start learning.
      </Typography>

      {/* Category chips with problemCounts (sidebar-style chip row). */}
      <Box aria-label="Problem categories" className="flex flex-wrap gap-2">
        {categories.isPending ? (
          <Skeleton width={320} />
        ) : categories.isError ? (
          <Alert severity="error" aria-label="Categories failed to load">
            {errorText(categories.error)}
          </Alert>
        ) : (
          <>
            <Chip
              label="All categories"
              onClick={() => handleCategory(null)}
              color={categorySlug === null ? 'primary' : 'default'}
              variant={categorySlug === null ? 'filled' : 'outlined'}
              aria-pressed={categorySlug === null}
            />
            {(categories.data ?? []).map((category) => (
              <Chip
                key={category.id}
                label={`${category.name} (${category.problemCount})`}
                onClick={() => handleCategory(category.slug)}
                color={categorySlug === category.slug ? 'primary' : 'default'}
                variant={categorySlug === category.slug ? 'filled' : 'outlined'}
                aria-pressed={categorySlug === category.slug}
              />
            ))}
          </>
        )}
      </Box>

      {/* Difficulty filter. */}
      <Box className="flex flex-wrap items-center gap-3">
        <ToggleButtonGroup
          size="small"
          value={difficulty}
          exclusive
          onChange={(_event, value: DifficultyFilter | null) => {
            if (value !== null) {
              handleDifficulty(value)
            }
          }}
          aria-label="Difficulty filter"
        >
          {DIFFICULTY_FILTERS.map((option) => (
            <ToggleButton key={option.value} value={option.value}>
              {option.label}
            </ToggleButton>
          ))}
        </ToggleButtonGroup>
        {data !== undefined && (
          <Typography variant="body2" color="text.secondary" aria-live="polite">
            {`${data.totalElements} problem${data.totalElements === 1 ? '' : 's'}`}
          </Typography>
        )}
      </Box>

      {/* Problem rows / loading / error / empty states. */}
      {problems.isPending ? (
        <Box aria-label="Loading problems" className="flex flex-col gap-2">
          {Array.from({ length: 8 }, (_, index) => (
            <Skeleton key={index} />
          ))}
        </Box>
      ) : problems.isError ? (
        <Alert severity="error" aria-label="Problems failed to load">
          {errorText(problems.error)}
        </Alert>
      ) : data !== undefined && data.content.length === 0 ? (
        <Alert severity="info" aria-label="No problems match">
          No problems match the current filters. Try clearing the category or difficulty filter.
        </Alert>
      ) : data !== undefined ? (
        <>
          <Paper variant="outlined" aria-label="Problem list">
            {data.content.map((problem) => (
              <Box
                key={problem.id}
                className="flex flex-wrap items-center gap-3 border-b border-gray-100 px-3 py-2 last:border-b-0"
              >
                <Typography
                  variant="body2"
                  color="text.secondary"
                  className="w-12 shrink-0"
                  aria-label={`Position ${problem.position}`}
                >
                  {`#${problem.position}`}
                </Typography>
                <Typography
                  component={RouterLink}
                  to={`/learn/${problem.slug}`}
                  className="flex-1 no-underline hover:underline"
                >
                  {problem.title}
                </Typography>
                <Chip
                  size="small"
                  color={DIFFICULTY_CHIP_COLOR[problem.difficulty]}
                  label={DIFFICULTY_LABEL[problem.difficulty]}
                  aria-label={`Difficulty ${DIFFICULTY_LABEL[problem.difficulty]}`}
                />
              </Box>
            ))}
          </Paper>

          {/* Envelope-driven pagination. */}
          {totalPages > 1 && (
            <Box className="flex items-center gap-2">
              <Button
                onClick={() => setPage((current) => Math.max(0, current - 1))}
                disabled={page === 0}
                aria-label="Previous page"
              >
                Previous
              </Button>
              <Typography variant="body2" aria-live="polite">
                {`Page ${data.page + 1} of ${totalPages}`}
              </Typography>
              <Button
                onClick={() => setPage((current) => Math.min(totalPages - 1, current + 1))}
                disabled={page + 1 >= totalPages}
                aria-label="Next page"
              >
                Next
              </Button>
            </Box>
          )}
        </>
      ) : null}
    </Container>
  )
}
