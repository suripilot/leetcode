import { beforeEach, describe, expect, it } from 'vitest'
import {
  DEFAULT_MODE,
  LEARNING_MODES,
  MODE_MAPPINGS,
  isLearningMode,
  loadStoredMode,
  saveMode,
  sectionOpenStateFor,
  type LearningMode,
  type SectionId,
} from './modes'

/**
 * The six-mode PURE DATA mapping (decision D6, P5-u2 deliverable 4): the
 * required table verbatim — per-mode visibility / collapse / hints /
 * emphasis / order — plus localStorage persistence per problem.
 */

const ALL_SECTIONS: SectionId[] = [
  'explanation',
  'visualization',
  'approaches',
  'trace',
  'workspace',
  'testCases',
  'complexity',
  'knowledgeChecks',
]

describe('mode switcher mapping (the required table)', () => {
  it('offers exactly the six modes, Guided first as the default', () => {
    expect(LEARNING_MODES.map((option) => option.id)).toEqual([
      'guided',
      'practice',
      'revision',
      'interview',
      'challenge',
      'visual',
    ])
    expect(DEFAULT_MODE).toBe('guided')
  })

  it('Guided: all sections visible in order, nothing collapsed, hints expanded', () => {
    const mapping = MODE_MAPPINGS.guided
    expect(mapping.order).toEqual(ALL_SECTIONS)
    for (const id of ALL_SECTIONS) {
      expect(mapping.sections[id].visible).toBe(true)
      expect(mapping.sections[id].collapsed).toBe(false)
      expect(mapping.sections[id].emphasized).toBe(false)
    }
    expect(mapping.sections.explanation.hintsVisible).toBe(true)
    expect(mapping.sections.explanation.hintsExpanded).toBe(true)
    // Section F (P5-u3a): visible in Guided, hints panel on.
    expect(mapping.sections.workspace.visible).toBe(true)
    expect(mapping.sections.workspace.hintsVisible).toBe(true)
  })

  it('Practice: explanation + approaches collapsed behind reveals; viz + checks open', () => {
    const mapping = MODE_MAPPINGS.practice
    expect(mapping.sections.explanation.collapsed).toBe(true)
    expect(mapping.sections.approaches.collapsed).toBe(true)
    expect(mapping.sections.visualization.collapsed).toBe(false)
    expect(mapping.sections.knowledgeChecks.collapsed).toBe(false)
    // Section F: visible + open in Practice.
    expect(mapping.sections.workspace.visible).toBe(true)
    expect(mapping.sections.workspace.collapsed).toBe(false)
    for (const id of ALL_SECTIONS) {
      expect(mapping.sections[id].visible).toBe(true)
    }
  })

  it('Revision: explanation + complexity + checks prominent; trace + visualization + workspace collapsed', () => {
    const mapping = MODE_MAPPINGS.revision
    expect(mapping.sections.explanation.emphasized).toBe(true)
    expect(mapping.sections.complexity.emphasized).toBe(true)
    expect(mapping.sections.knowledgeChecks.emphasized).toBe(true)
    expect(mapping.sections.trace.collapsed).toBe(true)
    expect(mapping.sections.visualization.collapsed).toBe(true)
    expect(mapping.sections.workspace.collapsed).toBe(true)
  })

  it('Interview: hints hidden, checks hidden, approaches behind reveal, visualization available', () => {
    const mapping = MODE_MAPPINGS.interview
    expect(mapping.sections.explanation.hintsVisible).toBe(false)
    expect(mapping.sections.explanation.collapsed).toBe(false)
    expect(mapping.sections.knowledgeChecks.visible).toBe(false)
    expect(mapping.sections.approaches.collapsed).toBe(true)
    expect(mapping.sections.visualization.visible).toBe(true)
    expect(mapping.sections.visualization.collapsed).toBe(false)
    // Section F: visible, but the hints panel is hidden with the mode's hints.
    expect(mapping.sections.workspace.visible).toBe(true)
    expect(mapping.sections.workspace.collapsed).toBe(false)
    expect(mapping.sections.workspace.hintsVisible).toBe(false)
  })

  it('Challenge: checks FIRST, hints hidden, approaches hidden, the rest collapsed', () => {
    const mapping = MODE_MAPPINGS.challenge
    expect(mapping.order[0]).toBe('knowledgeChecks')
    expect(mapping.sections.knowledgeChecks.emphasized).toBe(true)
    expect(mapping.sections.explanation.hintsVisible).toBe(false)
    expect(mapping.sections.explanation.collapsed).toBe(true)
    expect(mapping.sections.approaches.visible).toBe(false)
    expect(mapping.sections.visualization.collapsed).toBe(true)
    expect(mapping.sections.trace.collapsed).toBe(true)
    expect(mapping.sections.workspace.collapsed).toBe(true)
    expect(mapping.sections.workspace.hintsVisible).toBe(false)
    expect(mapping.sections.testCases.collapsed).toBe(true)
    expect(mapping.sections.complexity.collapsed).toBe(true)
  })

  it('Visual: visualization first + enlarged; every other section collapsed', () => {
    const mapping = MODE_MAPPINGS.visual
    expect(mapping.order[0]).toBe('visualization')
    expect(mapping.sections.visualization.emphasized).toBe(true)
    expect(mapping.sections.workspace.collapsed).toBe(true)
    for (const id of ALL_SECTIONS) {
      if (id !== 'visualization') {
        expect(mapping.sections[id].collapsed).toBe(true)
      }
    }
  })

  it('sectionOpenStateFor derives initial open flags (collapsed => closed)', () => {
    const guidedOpen = sectionOpenStateFor('guided')
    for (const id of ALL_SECTIONS) {
      expect(guidedOpen[id]).toBe(true)
    }
    const visualOpen = sectionOpenStateFor('visual')
    expect(visualOpen.visualization).toBe(true)
    expect(visualOpen.explanation).toBe(false)
    expect(visualOpen.workspace).toBe(false)
    expect(visualOpen.knowledgeChecks).toBe(false)
  })

  it('every mode covers exactly the known section vocabulary', () => {
    for (const option of LEARNING_MODES) {
      const mapping = MODE_MAPPINGS[option.id]
      expect([...mapping.order].sort()).toEqual([...ALL_SECTIONS].sort())
      for (const id of ALL_SECTIONS) {
        expect(mapping.sections[id]).toBeDefined()
      }
    }
  })
})

describe('mode persistence (localStorage, per problem)', () => {
  beforeEach(() => {
    window.localStorage.clear()
  })

  it('defaults to Guided when nothing is stored', () => {
    expect(loadStoredMode('two-sum')).toBe('guided')
  })

  it('round-trips a stored mode and keeps problems independent', () => {
    saveMode('two-sum', 'challenge')
    expect(loadStoredMode('two-sum')).toBe('challenge')
    expect(loadStoredMode('3sum')).toBe('guided')
    expect(window.localStorage.getItem('leetcode150.learningMode:two-sum')).toBe('challenge')
  })

  it('falls back to the default for a corrupt or unknown stored value', () => {
    window.localStorage.setItem('leetcode150.learningMode:two-sum', 'not-a-mode')
    expect(loadStoredMode('two-sum')).toBe('guided')
    window.localStorage.setItem('leetcode150.learningMode:two-sum', '{"broken":true}')
    expect(loadStoredMode('two-sum')).toBe('guided')
  })

  it('isLearningMode narrows the mode vocabulary', () => {
    expect(isLearningMode('guided')).toBe(true)
    expect(isLearningMode('turbo')).toBe(false)
    const mode: LearningMode = 'revision'
    expect(isLearningMode(mode)).toBe(true)
  })
})
