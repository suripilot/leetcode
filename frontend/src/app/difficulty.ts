import type { ProblemDifficulty } from '../api/types'

/** Shared difficulty display helpers (roadmap + learning pages). */

export const DIFFICULTY_LABEL: Record<ProblemDifficulty, string> = {
  EASY: 'Easy',
  MEDIUM: 'Medium',
  HARD: 'Hard',
}

export const DIFFICULTY_CHIP_COLOR: Record<ProblemDifficulty, 'success' | 'warning' | 'error'> = {
  EASY: 'success',
  MEDIUM: 'warning',
  HARD: 'error',
}
