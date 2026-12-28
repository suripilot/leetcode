import { useEffect, useState } from 'react'
import {
  Alert,
  Box,
  Button,
  Paper,
  ToggleButton,
  ToggleButtonGroup,
  Typography,
} from '@mui/material'
import type { VisualizationStep } from '../api/types'
import { getPrimitiveRenderer } from './primitives'
import { useReducedMotion } from './useReducedMotion'

/**
 * The visualization player (P5-u2 deliverable 4 § B). Controls: prev, next,
 * play/pause with a speed selector (0.5x/1x/2x), reset; a `n / N` step
 * counter; boundary clamping; autoplay stops at the last step. The step body
 * renders through the primitive registry — an unregistered primitive is a
 * supported state (graceful fallback, no crash).
 *
 * Accessibility: native buttons (keyboard operable), aria-labels on every
 * control, polite live region on the step counter. `prefers-reduced-motion`
 * disables autoplay entirely — stepping stays manual (decision D9/umbrella).
 */

/** Autoplay interval at 1x speed; the selector scales it. */
const BASE_STEP_INTERVAL_MS = 1000

export const PLAYBACK_SPEEDS = [0.5, 1, 2] as const

export type PlaybackSpeed = (typeof PLAYBACK_SPEEDS)[number]

export interface VisualizationPlayerProps {
  /** Primitive name from the visualization summary (registry key). */
  primitive: string
  /** The full step sequence for the problem. */
  steps: VisualizationStep[]
  /** Visual mode asks for an enlarged rendering. */
  enlarged?: boolean
}

export function VisualizationPlayer({
  primitive,
  steps,
  enlarged = false,
}: VisualizationPlayerProps) {
  const renderer = getPrimitiveRenderer(primitive)
  const reducedMotion = useReducedMotion()
  const [index, setIndex] = useState(0)
  const [playing, setPlaying] = useState(false)
  const [speed, setSpeed] = useState<PlaybackSpeed>(1)
  const stepCount = steps.length

  // A new sequence (problem navigation, refetch) restarts at step 0, paused —
  // the Guided-mode contract ("visualization paused at step 0").
  useEffect(() => {
    setIndex(0)
    setPlaying(false)
  }, [steps])

  // Autoplay timer; the speed selector scales the interval.
  useEffect(() => {
    if (!playing || stepCount === 0) {
      return
    }
    const interval = window.setInterval(() => {
      setIndex((current) => Math.min(current + 1, stepCount - 1))
    }, BASE_STEP_INTERVAL_MS / speed)
    return () => window.clearInterval(interval)
  }, [playing, speed, stepCount])

  // Autoplay stops at the last step (boundary clamp doubles as the stop).
  useEffect(() => {
    if (playing && stepCount > 0 && index >= stepCount - 1) {
      setPlaying(false)
    }
  }, [playing, index, stepCount])

  const goTo = (next: number): void => {
    setIndex(Math.max(0, Math.min(stepCount - 1, next)))
  }

  // Registry miss: graceful fallback, never a crash (deliverable 4 bullet).
  if (renderer === undefined) {
    return (
      <Alert severity="info" aria-label="Visualization unavailable">
        No visualization renderer is registered for the &quot;{primitive}&quot; primitive yet — the
        step data is safe, the visuals arrive with a later primitive.
      </Alert>
    )
  }

  if (stepCount === 0) {
    return (
      <Alert severity="info" aria-label="No visualization steps">
        No visualization steps are published for this problem yet.
      </Alert>
    )
  }

  const current = steps[index] as VisualizationStep

  return (
    <Box className="flex flex-col gap-3" role="group" aria-label="Visualization player">
      <Box className="flex flex-wrap items-center gap-2">
        // Visible text must be contained in the accessible name (axe //
        label-content-name-mismatch): "Previous" ⊂ "Previous step".
        <Button onClick={() => goTo(index - 1)} disabled={index === 0} aria-label="Previous step">
          Previous
        </Button>
        <Button
          onClick={() => goTo(index + 1)}
          disabled={index === stepCount - 1}
          aria-label="Next step"
        >
          Next
        </Button>
        <Button
          onClick={() => setPlaying((wasPlaying) => !wasPlaying)}
          disabled={reducedMotion}
          aria-label={playing ? 'Pause playback' : 'Play visualization'}
        >
          {playing ? 'Pause' : 'Play'}
        </Button>
        <Button
          onClick={() => {
            setIndex(0)
            setPlaying(false)
          }}
          disabled={index === 0 && !playing}
          aria-label="Reset to first step"
        >
          Reset
        </Button>
        <ToggleButtonGroup
          size="small"
          value={speed}
          exclusive
          onChange={(_event, value: PlaybackSpeed | null) => {
            if (value !== null) {
              setSpeed(value)
            }
          }}
          aria-label="Playback speed"
        >
          {PLAYBACK_SPEEDS.map((option) => (
            <ToggleButton key={option} value={option} aria-label={`${option}x speed`}>
              {`${option}x`}
            </ToggleButton>
          ))}
        </ToggleButtonGroup>
        <Typography variant="body2" aria-live="polite" aria-label="Step position">
          {`Step ${index + 1} / ${stepCount}`}
        </Typography>
      </Box>
      {reducedMotion && (
        <Typography variant="caption" color="text.secondary">
          Autoplay is off because you prefer reduced motion — step through manually.
        </Typography>
      )}
      <Paper variant="outlined" className="p-3">
        {renderer({ steps, step: current, stepIndex: index, stepCount, enlarged })}
      </Paper>
    </Box>
  )
}
