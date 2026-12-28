import type { ReactNode } from 'react'
import {
  Box,
  Button,
  Chip,
  Paper,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Typography,
} from '@mui/material'
import type { PublishedContent } from '../api/types'
import { VisualizationSection } from '../visualization/VisualizationSection'
import { WorkspaceSection } from './WorkspaceSection'
import { MODE_MAPPINGS, type LearningMode, type SectionId } from './modes'
import { KnowledgeChecks } from './KnowledgeChecks'

/**
 * The published-content sections (P5-u2 deliverable 4 + P5-u3a section F),
 * rendered in the order the active mode's PURE DATA mapping prescribes
 * (decision D6): A explanation, B visualization, C/D approaches, E execution
 * trace, F workspace (Monaco + run/submit), G test cases (read-only),
 * H complexity comparison, I knowledge checks.
 */

export const SECTION_TITLES: Record<SectionId, string> = {
  explanation: 'Explanation',
  visualization: 'Visualization',
  approaches: 'Approaches',
  trace: 'Execution trace',
  workspace: 'Workspace',
  testCases: 'Test cases',
  complexity: 'Complexity comparison',
  knowledgeChecks: 'Knowledge checks',
}

interface SectionCardProps {
  title: string
  open: boolean
  emphasized: boolean
  onToggle: () => void
  children: ReactNode
}

/** One collapsible section card; "Reveal" opens collapsed bodies. */
function SectionCard({ title, open, emphasized, onToggle, children }: SectionCardProps) {
  return (
    <Paper
      variant="outlined"
      className="flex flex-col gap-3 p-4"
      elevation={emphasized ? 4 : 0}
      sx={emphasized ? { borderColor: 'primary.main' } : undefined}
      aria-label={`${title} section`}
    >
      <Box className="flex flex-wrap items-center justify-between gap-2">
        <Typography variant="h6" component="h2">
          {title}
        </Typography>
        <Button
          onClick={onToggle}
          size="small"
          aria-expanded={open}
          aria-label={`${open ? 'Hide' : 'Reveal'} ${title}`}
        >
          {open ? 'Hide' : 'Reveal'}
        </Button>
      </Box>
      {open && children}
    </Paper>
  )
}

export interface ContentSectionsProps {
  content: PublishedContent
  /** The problem UUID — the workspace's run/submit body needs it. */
  problemId: string
  slug: string
  mode: LearningMode
  /** Per-section open/closed state (initial values come from the mode mapping). */
  openSections: Record<SectionId, boolean>
  hintsOpen: boolean
  onToggleSection: (id: SectionId) => void
  onToggleHints: () => void
}

export function ContentSections({
  content,
  problemId,
  slug,
  mode,
  openSections,
  hintsOpen,
  onToggleSection,
  onToggleHints,
}: ContentSectionsProps) {
  const mapping = MODE_MAPPINGS[mode]

  const renderBody = (id: SectionId): ReactNode => {
    switch (id) {
      // --- A: explanation (paragraphs + hints panel) -------------------------
      case 'explanation':
        return (
          <Box className="flex flex-col gap-3">
            {content.explanation.paragraphs.map((paragraph, index) => (
              <Typography key={index}>{paragraph}</Typography>
            ))}
            {mapping.sections.explanation.hintsVisible && (
              <Box className="flex flex-col gap-2">
                <Box>
                  <Button
                    onClick={onToggleHints}
                    size="small"
                    aria-expanded={hintsOpen}
                    aria-label={hintsOpen ? 'Hide hints' : 'Show hints'}
                  >
                    {hintsOpen ? 'Hide hints' : 'Show hints'}
                  </Button>
                </Box>
                {hintsOpen && (
                  <Box
                    component="ol"
                    aria-label="Hints"
                    className="ml-5 flex list-decimal flex-col gap-1"
                  >
                    {content.explanation.hints.map((hint, index) => (
                      <Box component="li" key={index}>
                        {hint}
                      </Box>
                    ))}
                  </Box>
                )}
              </Box>
            )}
          </Box>
        )

      // --- B: visualization player (primitive registry) -----------------------
      case 'visualization':
        return (
          <VisualizationSection
            visualization={content.visualization}
            enlarged={mapping.sections.visualization.emphasized}
          />
        )

      // --- C + D: approaches (prose + code + complexity) ----------------------
      case 'approaches':
        return (
          <Box className="flex flex-col gap-4">
            {content.approaches.map((approach) => (
              <Paper
                key={approach.name}
                variant="outlined"
                className="flex flex-col gap-2 p-3"
                aria-label={`Approach ${approach.name}`}
              >
                <Box className="flex flex-wrap items-center gap-2">
                  <Typography variant="subtitle1" sx={{ fontWeight: 700 }}>
                    {approach.name}
                  </Typography>
                  <Chip
                    size="small"
                    variant="outlined"
                    label={approach.language}
                    aria-label={`Code language ${approach.language}`}
                  />
                </Box>
                <Typography variant="body2">{approach.description}</Typography>
                <Box
                  component="pre"
                  aria-label={`Code for ${approach.name}`}
                  className="overflow-x-auto rounded bg-gray-100 p-3 text-sm"
                >
                  <code>{approach.code}</code>
                </Box>
                <Typography variant="body2" color="text.secondary">
                  {approach.notes}
                </Typography>
                <Box className="flex flex-wrap gap-2">
                  <Chip
                    size="small"
                    color="primary"
                    variant="outlined"
                    label={`Time ${approach.timeComplexity}`}
                  />
                  <Chip
                    size="small"
                    color="secondary"
                    variant="outlined"
                    label={`Space ${approach.spaceComplexity}`}
                  />
                </Box>
              </Paper>
            ))}
          </Box>
        )

      // --- E: execution trace (input/result + step table) ---------------------
      case 'trace':
        return (
          <Box className="flex flex-col gap-3">
            <Typography variant="body2" color="text.secondary">
              {`Approach: ${content.executionTrace.approach}`}
            </Typography>
            <Box className="flex flex-wrap gap-3">
              <Paper variant="outlined" className="p-2">
                <Typography variant="overline" color="text.secondary">
                  Input
                </Typography>
                <Box component="pre" className="m-0 text-sm">
                  <code>{JSON.stringify(content.executionTrace.input)}</code>
                </Box>
              </Paper>
              <Paper variant="outlined" className="p-2">
                <Typography variant="overline" color="text.secondary">
                  Result
                </Typography>
                <Box component="pre" className="m-0 text-sm">
                  <code>{JSON.stringify(content.executionTrace.result)}</code>
                </Box>
              </Paper>
            </Box>
            <TableContainer>
              <Table size="small" aria-label="Execution trace steps">
                <TableHead>
                  <TableRow>
                    {[
                      'Step',
                      'Index',
                      'Value',
                      'Complement',
                      'Hit',
                      'Hashmap state',
                      'Explanation',
                    ].map((header) => (
                      <TableCell key={header}>{header}</TableCell>
                    ))}
                  </TableRow>
                </TableHead>
                <TableBody>
                  {content.executionTrace.steps.map((traceStep) => (
                    <TableRow key={traceStep.step}>
                      <TableCell>{traceStep.step}</TableCell>
                      <TableCell>{traceStep.index}</TableCell>
                      <TableCell>{traceStep.value}</TableCell>
                      <TableCell>{traceStep.complement}</TableCell>
                      <TableCell>{traceStep.hit ? 'yes' : 'no'}</TableCell>
                      <TableCell>{JSON.stringify(traceStep.hashmapState)}</TableCell>
                      <TableCell>{traceStep.explanation}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          </Box>
        )

      // --- F: workspace (Monaco editor + run/submit + drafts + hints) ---------
      case 'workspace':
        // key={slug}: a route-param swap must re-hydrate the per-problem draft.
        return (
          <WorkspaceSection
            key={slug}
            problemId={problemId}
            slug={slug}
            hints={content.explanation.hints}
            hintsVisible={mapping.sections.workspace.hintsVisible}
            hintsExpanded={mapping.sections.workspace.hintsExpanded}
          />
        )

      // --- G: test cases (read-only; hidden cases never appear in content) ----
      case 'testCases':
        return (
          <Box className="flex flex-col gap-3">
            <Typography variant="body2" color="text.secondary">
              Hidden test cases run server-side in the sandbox — pass/fail results arrive with the
              code workspace.
            </Typography>
            {content.testCases.map((testCase) => (
              <Paper
                key={testCase.id}
                variant="outlined"
                className="flex flex-col gap-1 p-3"
                aria-label={`Test case ${testCase.id}`}
              >
                <Typography variant="subtitle2">{`Case ${testCase.id}`}</Typography>
                <Typography variant="body2">
                  Input: <code>{JSON.stringify(testCase.input)}</code>
                </Typography>
                <Typography variant="body2">
                  Expected output: <code>{JSON.stringify(testCase.expectedOutput)}</code>
                </Typography>
                <Typography variant="body2" color="text.secondary">
                  {testCase.explanation}
                </Typography>
              </Paper>
            ))}
          </Box>
        )

      // --- H: complexity comparison -------------------------------------------
      case 'complexity':
        return (
          <Box className="flex flex-col gap-3">
            <Typography>{content.complexityComparison.summary}</Typography>
            <Box className="flex flex-wrap gap-3">
              <Paper variant="outlined" className="p-3" sx={{ minWidth: 200 }}>
                <Typography variant="subtitle1" sx={{ fontWeight: 700 }}>
                  Optimized
                </Typography>
                <Typography variant="body2">
                  {`Time: ${content.complexityComparison.optimized.time}`}
                </Typography>
                <Typography variant="body2">
                  {`Space: ${content.complexityComparison.optimized.space}`}
                </Typography>
              </Paper>
              <Paper variant="outlined" className="p-3" sx={{ minWidth: 200 }}>
                <Typography variant="subtitle1" sx={{ fontWeight: 700 }}>
                  Brute force
                </Typography>
                <Typography variant="body2">
                  {`Time: ${content.complexityComparison.bruteForce.time}`}
                </Typography>
                <Typography variant="body2">
                  {`Space: ${content.complexityComparison.bruteForce.space}`}
                </Typography>
              </Paper>
            </Box>
          </Box>
        )

      // --- I: knowledge checks (client-side grading, D6) -----------------------
      case 'knowledgeChecks':
        // key={slug}: a route-param swap must re-hydrate persisted answers.
        return <KnowledgeChecks key={slug} slug={slug} checks={content.knowledgeChecks} />
    }
  }

  return (
    <>
      {mapping.order.map((id) => {
        const state = mapping.sections[id]
        if (!state.visible) {
          return null
        }
        const open = openSections[id]
        return (
          <SectionCard
            key={id}
            title={SECTION_TITLES[id]}
            open={open}
            emphasized={state.emphasized}
            onToggle={() => onToggleSection(id)}
          >
            {renderBody(id)}
          </SectionCard>
        )
      })}
    </>
  )
}
