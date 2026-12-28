/**
 * Learning modes (decision D6): a PURE DATA view-layer mapping over the same
 * published content — per-section visibility / collapse / hints / emphasis /
 * order. No backend involvement, no new endpoints. The selected mode persists
 * per problem in localStorage; knowledge-check answers are graded client-side
 * (server-side tracking is an explicit follow-up, not this unit).
 *
 * The mapping table below encodes the brief's required modes verbatim
 * (docs/briefs/P5-u2-catalog-learning.md § deliverable 4):
 * - Guided:    all sections visible in order; hints expanded; visualization
 *              paused at step 0 (the player's initial state); checks open.
 * - Practice:  explanation paragraphs collapsed; approaches behind "reveal"
 *              toggles (the section header toggle reveals them); visualization
 *              + checks open.
 * - Revision:  explanation + complexityComparison + checks prominent; trace +
 *              visualization collapsed.
 * - Interview: explanation paragraphs visible, hints hidden; approaches behind
 *              reveal; checks hidden; visualization available.
 * - Challenge: hints hidden; approaches hidden; checks FIRST (before any
 *              reveal); remaining sections collapsed.
 * - Visual:    visualization first and enlarged; all other sections collapsed.
 */

export type LearningMode = 'guided' | 'practice' | 'revision' | 'interview' | 'challenge' | 'visual'

export type SectionId =
  | 'explanation'
  | 'visualization'
  | 'approaches'
  | 'trace'
  | 'workspace'
  | 'testCases'
  | 'complexity'
  | 'knowledgeChecks'

export interface SectionModeState {
  /** The section renders at all. */
  visible: boolean
  /** The section starts collapsed — body behind the header reveal toggle. */
  collapsed: boolean
  /** The explanation hints panel renders inside the section body. */
  hintsVisible: boolean
  /** The hints panel starts expanded. */
  hintsExpanded: boolean
  /** Prominent / enlarged treatment. */
  emphasized: boolean
}

export interface ModeMapping {
  /** Render order of the sections. */
  order: SectionId[]
  sections: Record<SectionId, SectionModeState>
}

export interface LearningModeOption {
  id: LearningMode
  label: string
  description: string
}

export const LEARNING_MODES: LearningModeOption[] = [
  {
    id: 'guided',
    label: 'Guided',
    description: 'The full walk-through: every section open, hints expanded, checks ready.',
  },
  {
    id: 'practice',
    label: 'Practice',
    description: 'Explanation and approaches behind reveals; visualization and checks stay open.',
  },
  {
    id: 'revision',
    label: 'Revision',
    description:
      'Explanation, complexity comparison, and checks prominent; trace and visualization collapsed.',
  },
  {
    id: 'interview',
    label: 'Interview',
    description: 'Hints and checks hidden; approaches behind reveals; visualization available.',
  },
  {
    id: 'challenge',
    label: 'Challenge',
    description: 'Knowledge checks first; hints and approaches hidden; everything else collapsed.',
  },
  {
    id: 'visual',
    label: 'Visual',
    description: 'Visualization first and enlarged; all other sections collapsed.',
  },
]

export const DEFAULT_MODE: LearningMode = 'guided'

/**
 * Baseline order: A explanation, B visualization, C/D approaches, E trace,
 * F workspace, G tests, H complexity, I checks. The `workspace` entry is the
 * P5-u3 extension (deliverable 5): section F sits between trace and testCases.
 */
const BASE_ORDER: SectionId[] = [
  'explanation',
  'visualization',
  'approaches',
  'trace',
  'workspace',
  'testCases',
  'complexity',
  'knowledgeChecks',
]

function resolveSection(overrides: Partial<SectionModeState> = {}): SectionModeState {
  return {
    visible: true,
    collapsed: false,
    hintsVisible: true,
    hintsExpanded: true,
    emphasized: false,
    ...overrides,
  }
}

function resolveMapping(
  order: SectionId[],
  overrides: Partial<Record<SectionId, Partial<SectionModeState>>>,
): ModeMapping {
  const sections = {} as Record<SectionId, SectionModeState>
  for (const id of BASE_ORDER) {
    sections[id] = resolveSection(overrides[id])
  }
  return { order, sections }
}

function moveFirst(order: SectionId[], id: SectionId): SectionId[] {
  return [id, ...order.filter((sectionId) => sectionId !== id)]
}

export const MODE_MAPPINGS: Record<LearningMode, ModeMapping> = {
  // Guided: everything visible in baseline order, hints expanded, nothing collapsed.
  guided: resolveMapping(BASE_ORDER, {}),

  // Practice: explanation paragraphs + approaches behind reveals; the rest open.
  practice: resolveMapping(BASE_ORDER, {
    explanation: { collapsed: true },
    approaches: { collapsed: true },
  }),

  // Revision: explanation + complexity + checks prominent; trace + visualization + workspace collapsed.
  revision: resolveMapping(BASE_ORDER, {
    explanation: { emphasized: true },
    complexity: { emphasized: true },
    knowledgeChecks: { emphasized: true },
    trace: { collapsed: true },
    visualization: { collapsed: true },
    workspace: { collapsed: true },
  }),

  // Interview: hints hidden (including the workspace hints panel), checks hidden,
  // approaches behind reveal, visualization available, workspace visible.
  interview: resolveMapping(BASE_ORDER, {
    explanation: { hintsVisible: false },
    approaches: { collapsed: true },
    knowledgeChecks: { visible: false },
    workspace: { hintsVisible: false },
  }),

  // Challenge: checks first; hints hidden; approaches hidden; the rest collapsed.
  challenge: resolveMapping(moveFirst(BASE_ORDER, 'knowledgeChecks'), {
    knowledgeChecks: { emphasized: true },
    explanation: { collapsed: true, hintsVisible: false },
    visualization: { collapsed: true },
    approaches: { visible: false },
    trace: { collapsed: true },
    workspace: { collapsed: true, hintsVisible: false },
    testCases: { collapsed: true },
    complexity: { collapsed: true },
  }),

  // Visual: visualization first + enlarged; every other section collapsed.
  visual: resolveMapping(moveFirst(BASE_ORDER, 'visualization'), {
    visualization: { emphasized: true },
    explanation: { collapsed: true },
    approaches: { collapsed: true },
    trace: { collapsed: true },
    workspace: { collapsed: true },
    testCases: { collapsed: true },
    complexity: { collapsed: true },
    knowledgeChecks: { collapsed: true },
  }),
}

// --- localStorage persistence (per problem) --------------------------------------

const MODE_STORAGE_KEY_PREFIX = 'leetcode150.learningMode:'

const MODE_IDS: ReadonlySet<string> = new Set(LEARNING_MODES.map((mode) => mode.id))

export function isLearningMode(value: string): value is LearningMode {
  return MODE_IDS.has(value)
}

/** Stored mode for a problem, falling back to the default (Guided). */
export function loadStoredMode(slug: string): LearningMode {
  try {
    const stored = window.localStorage.getItem(MODE_STORAGE_KEY_PREFIX + slug)
    if (stored !== null && isLearningMode(stored)) {
      return stored
    }
  } catch {
    // Storage unavailable (private mode etc.): use the default.
  }
  return DEFAULT_MODE
}

export function saveMode(slug: string, mode: LearningMode): void {
  try {
    window.localStorage.setItem(MODE_STORAGE_KEY_PREFIX + slug, mode)
  } catch {
    // Storage unavailable: the selection simply will not persist.
  }
}

/** Initial open/closed state per section for a mode (collapsed sections start closed). */
export function sectionOpenStateFor(mode: LearningMode): Record<SectionId, boolean> {
  const mapping = MODE_MAPPINGS[mode]
  const state = {} as Record<SectionId, boolean>
  for (const id of BASE_ORDER) {
    state[id] = !mapping.sections[id].collapsed
  }
  return state
}
