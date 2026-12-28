import { afterEach, describe, expect, it, vi } from 'vitest'
import { act, fireEvent, render, screen, within } from '@testing-library/react'
import { VisualizationPlayer } from './VisualizationPlayer'
import twoSumSteps from '../test/fixtures/twoSumSteps.json'

/**
 * The visualization player (P5-u2 deliverable 4): prev/next/reset, boundary
 * clamping, timer-driven autoplay that STOPS at the last step, the speed
 * selector scaling the interval, the step counter, array/hashmap render
 * assertions against the REAL Two Sum step fixture, the registry-miss
 * fallback, and prefers-reduced-motion (no autoplay).
 */

const STEPS = twoSumSteps.steps

function renderPlayer(primitive = 'array-hashmap', steps = STEPS) {
  return render(<VisualizationPlayer primitive={primitive} steps={steps} />)
}

function clickButton(name: string | RegExp): void {
  fireEvent.click(screen.getByRole('button', { name }))
}

function stepCounter(): string {
  return screen.getByLabelText('Step position').textContent ?? ''
}

afterEach(() => {
  vi.useRealTimers()
  Reflect.deleteProperty(window, 'matchMedia')
})

describe('VisualizationPlayer — manual stepping', () => {
  it('starts paused at step 1 of 5 with Prev disabled (clamped low)', () => {
    renderPlayer()

    expect(stepCounter()).toBe('Step 1 / 5')
    expect(screen.getByRole('button', { name: 'Previous step' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Next step' })).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Play visualization' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Reset to first step' })).toBeDisabled()
  })

  it('next advances and prev goes back, with boundary clamping', () => {
    renderPlayer()

    clickButton('Next step')
    expect(stepCounter()).toBe('Step 2 / 5')
    clickButton('Next step')
    clickButton('Next step')
    clickButton('Next step')
    expect(stepCounter()).toBe('Step 5 / 5')
    expect(screen.getByRole('button', { name: 'Next step' })).toBeDisabled()

    clickButton('Previous step')
    expect(stepCounter()).toBe('Step 4 / 5')
    clickButton('Reset to first step')
    expect(stepCounter()).toBe('Step 1 / 5')
    // Clamped high AND low: at step 1, Prev is disabled (never below 0).
    expect(screen.getByRole('button', { name: 'Previous step' })).toBeDisabled()
  })
})

describe('VisualizationPlayer — autoplay', () => {
  it('advances on the 1x timer and STOPS at the last step', () => {
    vi.useFakeTimers()
    renderPlayer()

    clickButton('Play visualization')
    expect(screen.getByRole('button', { name: 'Pause playback' })).toBeInTheDocument()

    act(() => {
      vi.advanceTimersByTime(1000)
    })
    expect(stepCounter()).toBe('Step 2 / 5')

    act(() => {
      vi.advanceTimersByTime(3000)
    })
    expect(stepCounter()).toBe('Step 5 / 5')
    // Stopped at the end: the button flipped back to Play.
    expect(screen.getByRole('button', { name: 'Play visualization' })).toBeInTheDocument()

    // The timer is gone: further time does nothing.
    act(() => {
      vi.advanceTimersByTime(10_000)
    })
    expect(stepCounter()).toBe('Step 5 / 5')
  })

  it('the speed selector scales the interval (2x and 0.5x)', () => {
    vi.useFakeTimers()
    renderPlayer()

    fireEvent.click(screen.getByRole('button', { name: '2x speed' }))
    clickButton('Play visualization')
    act(() => {
      vi.advanceTimersByTime(500)
    })
    expect(stepCounter()).toBe('Step 2 / 5')

    // Back to step 1 at 0.5x: one second is NOT enough, two are.
    clickButton('Reset to first step')
    fireEvent.click(screen.getByRole('button', { name: '0.5x speed' }))
    clickButton('Play visualization')
    act(() => {
      vi.advanceTimersByTime(1000)
    })
    expect(stepCounter()).toBe('Step 1 / 5')
    act(() => {
      vi.advanceTimersByTime(1000)
    })
    expect(stepCounter()).toBe('Step 2 / 5')
  })
})

describe('VisualizationPlayer — array-hashmap rendering (real fixture)', () => {
  it('step 1 (scan) shows the array, the current position and complement 7', () => {
    renderPlayer()

    const player = screen.getByRole('group', { name: 'Visualization player' })
    // Scan chips: vocabulary + complement math.
    expect(within(player).getByText('scan')).toBeInTheDocument()
    expect(within(player).getByText('array')).toBeInTheDocument()
    expect(within(player).getByText(/target 9 - value 2 = 7/)).toBeInTheDocument()
    // Array cells with index/value; position 0 is current.
    expect(within(player).getByLabelText('Position 0, value 2, current')).toBeInTheDocument()
    expect(within(player).getByLabelText('Position 1, value 7')).toBeInTheDocument()
    expect(within(player).getByLabelText('Position 3, value 15')).toBeInTheDocument()
    // Empty hashmap at step 1.
    expect(within(player).getByText('empty')).toBeInTheDocument()
  })

  it('the record step fills the hashmap and the final lookup surfaces note + result', () => {
    renderPlayer()
    const player = screen.getByRole('group', { name: 'Visualization player' })

    // Step 3 is the record: hashmap gains 2 at position 0.
    clickButton('Next step')
    clickButton('Next step')
    expect(stepCounter()).toBe('Step 3 / 5')
    expect(within(player).getByText('2 at position 0')).toBeInTheDocument()
    expect(within(player).getByLabelText('Position 0, value 2, current')).toBeInTheDocument()

    // Step 5 is the final hit lookup: note verbatim + result positions highlighted.
    clickButton('Next step')
    clickButton('Next step')
    expect(stepCounter()).toBe('Step 5 / 5')
    expect(within(player).getByText(/complement 2 was seen at position 0/)).toBeInTheDocument()
    expect(within(player).getByText('hit - complement 2 was seen')).toBeInTheDocument()
    expect(
      within(player).getByLabelText('Position 0, value 2, part of the result'),
    ).toBeInTheDocument()
    expect(
      within(player).getByLabelText('Position 1, value 7, part of the result'),
    ).toBeInTheDocument()
  })

  it('falls back gracefully on a registry miss (unknown primitive)', () => {
    renderPlayer('quantum-sort')

    expect(
      screen.getByText(/No visualization renderer is registered for the "quantum-sort" primitive/),
    ).toBeInTheDocument()
    expect(screen.queryByLabelText('Step position')).not.toBeInTheDocument()
  })
})

describe('VisualizationPlayer — prefers-reduced-motion', () => {
  function stubMatchMedia(matches: boolean): void {
    const matchMediaMock = vi.fn((query: string) => {
      return {
        matches,
        media: query,
        onchange: null,
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
        addListener: vi.fn(),
        removeListener: vi.fn(),
        dispatchEvent: vi.fn(() => false),
      }
    })
    Object.defineProperty(window, 'matchMedia', {
      value: matchMediaMock,
      configurable: true,
      writable: true,
    })
  }

  it('disables autoplay and says so when reduced motion is preferred', () => {
    stubMatchMedia(true)
    renderPlayer()

    expect(screen.getByRole('button', { name: 'Play visualization' })).toBeDisabled()
    expect(
      screen.getByText(/Autoplay is off because you prefer reduced motion/),
    ).toBeInTheDocument()
    // Manual stepping still works.
    clickButton('Next step')
    expect(stepCounter()).toBe('Step 2 / 5')
  })

  it('keeps autoplay available without the preference', () => {
    stubMatchMedia(false)
    renderPlayer()

    expect(screen.getByRole('button', { name: 'Play visualization' })).toBeEnabled()
    expect(screen.queryByText(/Autoplay is off/)).not.toBeInTheDocument()
  })
})
