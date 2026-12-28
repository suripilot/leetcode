import { useRef, useState } from 'react'
import { Alert, Box, Button, Chip, Container, Link, Skeleton, Typography } from '@mui/material'
import { Link as RouterLink, useParams } from 'react-router'
import { ApiError } from '../api/errors'
import { useCategories, useProblemDetail } from '../api/queries'
import { DIFFICULTY_CHIP_COLOR, DIFFICULTY_LABEL } from '../app/difficulty'
import { ContentSections } from '../learning/ContentSections'
import { ModeSwitcher } from '../learning/ModeSwitcher'
import { ProgressNotesPanel } from '../learning/ProgressNotesPanel'
import {
  MODE_MAPPINGS,
  loadStoredMode,
  saveMode,
  sectionOpenStateFor,
  type LearningMode,
  type SectionId,
} from '../learning/modes'
import type { PublishedContent } from '../api/types'

/**
 * The learning page (`/learn/:slug`, P5-u2 deliverable 4): header (title,
 * difficulty chip, topic chips, sourceUrl external link, position/category
 * context), the six-mode switcher (D6), then the published content sections
 * A, B, C/D, E, F, G, H, I via ContentSections (section F — the Monaco
 * workspace — ships in P5 unit 3a).
 *
 * D7: `content: null` problems still render header metadata + topics +
 * sourceUrl with a graceful "rich content is being authored" state — no
 * dead links, no errors, navigation out stays healthy. A 404 slug (actual
 * status verified live 2026-12-27) renders a not-found state.
 */

function errorText(error: unknown): string {
  if (error instanceof ApiError) {
    return error.userMessage
  }
  return 'The problem could not be loaded. Please try again.'
}

export default function LearnProblemPage() {
  const params = useParams<{ slug: string }>()
  const slug = params.slug ?? ''
  const detail = useProblemDetail(slug)
  const categories = useCategories()

  // Per-problem view state (D6): mode + section open/closed + hints panel,
  // all seeded from localStorage / the mode mapping.
  const [mode, setMode] = useState<LearningMode>(() => loadStoredMode(slug))
  const [openSections, setOpenSections] = useState<Record<SectionId, boolean>>(() =>
    sectionOpenStateFor(loadStoredMode(slug)),
  )
  const [hintsOpen, setHintsOpen] = useState<boolean>(
    () => MODE_MAPPINGS[loadStoredMode(slug)].sections.explanation.hintsExpanded,
  )

  // Route-param swap (same component instance): reload per-problem state.
  const lastSlug = useRef(slug)
  if (lastSlug.current !== slug) {
    lastSlug.current = slug
    const stored = loadStoredMode(slug)
    setMode(stored)
    setOpenSections(sectionOpenStateFor(stored))
    setHintsOpen(MODE_MAPPINGS[stored].sections.explanation.hintsExpanded)
  }

  const handleModeChange = (next: LearningMode): void => {
    setMode(next)
    saveMode(slug, next)
    setOpenSections(sectionOpenStateFor(next))
    setHintsOpen(MODE_MAPPINGS[next].sections.explanation.hintsExpanded)
  }

  const toggleSection = (id: SectionId): void => {
    setOpenSections((current) => ({ ...current, [id]: !current[id] }))
  }

  if (detail.isPending) {
    return (
      <Container maxWidth="lg" className="flex flex-col gap-3 py-6" aria-label="Loading problem">
        <Skeleton />
        <Skeleton />
        <Skeleton />
      </Container>
    )
  }

  if (detail.isError) {
    const notFound = detail.error instanceof ApiError && detail.error.status === 404
    return (
      <Container maxWidth="lg" className="py-6">
        <Alert
          severity={notFound ? 'info' : 'error'}
          aria-label={notFound ? 'Problem not found' : 'Problem failed to load'}
        >
          {notFound
            ? `No problem exists at "${slug}". It may have been renamed — head back to the catalog.`
            : errorText(detail.error)}
        </Alert>
        <Box className="mt-3">
          <Button component={RouterLink} to="/problems" size="small">
            Back to the catalog
          </Button>
        </Box>
      </Container>
    )
  }

  const problem = detail.data
  const content: PublishedContent | null = problem.content
  const categoryName = categories.data?.find((entry) => entry.id === problem.categoryId)?.name

  return (
    <Container maxWidth="lg" className="flex flex-col gap-4 py-6">
      {/* Header: title, difficulty, topics, sourceUrl, position/category. */}
      <Box className="flex flex-col gap-2">
        <Box className="flex flex-wrap items-center gap-2">
          <Typography variant="h4" component="h1">
            {problem.title}
          </Typography>
          <Chip
            size="small"
            color={DIFFICULTY_CHIP_COLOR[problem.difficulty]}
            label={DIFFICULTY_LABEL[problem.difficulty]}
            aria-label={`Difficulty ${DIFFICULTY_LABEL[problem.difficulty]}`}
          />
          {problem.topics.map((topic) => (
            <Chip key={topic.slug} size="small" variant="outlined" label={topic.name} />
          ))}
        </Box>
        <Typography variant="body2" color="text.secondary">
          {`Problem #${problem.position}`}
          {categoryName !== undefined ? ` · ${categoryName}` : ''}
          {' · '}
          <Link href={problem.sourceUrl} target="_blank" rel="noreferrer">
            View on LeetCode
          </Link>
        </Typography>
        <Box>
          <Button component={RouterLink} to="/problems" size="small">
            Back to the catalog
          </Button>
        </Box>
      </Box>

      {content === null ? (
        // D7: graceful degradation for the 149 not-yet-authored problems.
        <Alert severity="info" aria-label="Rich content being authored">
          <Typography component="span" sx={{ fontWeight: 700 }}>
            Rich content is being authored.
          </Typography>{' '}
          This problem is part of the 150-problem catalog, but its explanation, approaches, trace
          and checks are not published yet. Pick another problem from the catalog or come back soon.
        </Alert>
      ) : (
        <>
          <ModeSwitcher mode={mode} onChange={handleModeChange} />
          <ContentSections
            content={content}
            problemId={problem.id}
            slug={slug}
            mode={mode}
            openSections={openSections}
            hintsOpen={hintsOpen}
            onToggleSection={toggleSection}
            onToggleHints={() => setHintsOpen((current) => !current)}
          />
        </>
      )}

      {/* Progress + notes: content-independent (S2) — renders for ALL problems,
          content-null included, below the content sections. */}
      <ProgressNotesPanel problemId={problem.id} />
    </Container>
  )
}
