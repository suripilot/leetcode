import { Alert, Box, Skeleton } from '@mui/material'
import { useVisualizationSteps } from '../api/queries'
import type { VisualizationRefContent } from '../api/types'
import { VisualizationPlayer } from './VisualizationPlayer'

/**
 * Section B wrapper: fetches the step sequence for the problem's
 * visualization and feeds the player. The published
 * `content.visualization.stepsEndpoint` is the relative
 * `/api/v1/visualizations/<problemId>/steps` path (verified live), which is
 * exactly what the typed hook calls — no hardcoded hosts, client-injected
 * correlation-id/Bearer for free (decision D3/D4).
 */
export interface VisualizationSectionProps {
  visualization: VisualizationRefContent
  /** Visual mode renders the primitive enlarged. */
  enlarged: boolean
}

export function VisualizationSection({ visualization, enlarged }: VisualizationSectionProps) {
  const steps = useVisualizationSteps(visualization.problemId)

  if (steps.isPending) {
    return (
      <Box aria-label="Loading visualization steps">
        <Skeleton />
        <Skeleton />
      </Box>
    )
  }

  if (steps.isError) {
    return (
      <Alert severity="error" aria-label="Visualization steps failed to load">
        The visualization steps could not be loaded. The rest of the page stays usable.
      </Alert>
    )
  }

  return (
    <VisualizationPlayer
      primitive={steps.data.primitive}
      steps={steps.data.steps}
      enlarged={enlarged}
    />
  )
}
