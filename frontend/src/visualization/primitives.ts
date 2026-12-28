import type { ReactNode } from 'react'
import { renderArrayHashmapStep } from './ArrayHashmapPrimitive'
import type { VisualizationStep } from '../api/types'

/**
 * Primitive registry for the visualization player. Renderers bind the live
 * step JSON of one primitive (`array-hashmap` today); future primitives plug
 * in by registering here WITHOUT touching the player (P5-u2 deliverable 4).
 *
 * A registry miss (unknown primitive name) is a supported state: the player
 * renders a graceful fallback instead of crashing.
 */

export interface PrimitiveRenderProps {
  /**
   * The full step sequence. Renderers may look back through earlier steps —
   * e.g. the final lookup carries result positions but no array payload, so
   * the renderer recovers the array from the nearest preceding scan/record.
   */
  steps: VisualizationStep[]
  /** The step to render (action/target vocabulary + payload). */
  step: VisualizationStep
  /** 0-based index of the step within the sequence. */
  stepIndex: number
  /** Total number of steps. */
  stepCount: number
  /** Visual mode asks for an enlarged rendering. */
  enlarged: boolean
}

export type PrimitiveRenderer = (props: PrimitiveRenderProps) => ReactNode

const registry = new Map<string, PrimitiveRenderer>()

export function registerPrimitive(name: string, renderer: PrimitiveRenderer): void {
  registry.set(name, renderer)
}

export function getPrimitiveRenderer(name: string): PrimitiveRenderer | undefined {
  return registry.get(name)
}

// Built-in primitive: registering here keeps the player decoupled from any
// concrete renderer (future primitives plug in the same way).
registerPrimitive('array-hashmap', renderArrayHashmapStep)
