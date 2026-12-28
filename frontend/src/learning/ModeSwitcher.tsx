import { Box, ToggleButton, ToggleButtonGroup, Typography } from '@mui/material'
import { LEARNING_MODES, type LearningMode } from './modes'

/**
 * The six-mode switcher (decision D6): a pure view-layer mapping over the
 * same published content. Selecting a mode re-maps section visibility,
 * collapse, emphasis and order; the choice persists per problem in
 * localStorage (handled by the page via loadStoredMode/saveMode).
 */

export interface ModeSwitcherProps {
  mode: LearningMode
  onChange: (mode: LearningMode) => void
}

export function ModeSwitcher({ mode, onChange }: ModeSwitcherProps) {
  return (
    <Box className="flex flex-col gap-1">
      <ToggleButtonGroup
        value={mode}
        exclusive
        size="small"
        onChange={(_event, value: LearningMode | null) => {
          if (value !== null) {
            onChange(value)
          }
        }}
        aria-label="Learning mode"
      >
        {LEARNING_MODES.map((option) => (
          <ToggleButton key={option.id} value={option.id}>
            {option.label}
          </ToggleButton>
        ))}
      </ToggleButtonGroup>
      <Typography variant="body2" color="text.secondary" aria-live="polite">
        {LEARNING_MODES.find((option) => option.id === mode)?.description}
      </Typography>
    </Box>
  )
}
