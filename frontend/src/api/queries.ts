import { useQuery } from '@tanstack/react-query'
import {
  fetchCategories,
  fetchProblemDetail,
  fetchProblems,
  fetchVisualizationSteps,
} from './catalog'
import type { ProblemListFilters } from './types'

/**
 * TanStack Query hooks for the catalog surface (P5 unit 2). Stable query keys:
 * filter objects are normalized to defined-only entries, so equivalent filter
 * sets hash to one cache entry (TanStack v5 hashes object keys structurally).
 */

export const catalogQueryKeys = {
  categories: () => ['categories'] as const,
  problems: (filters: ProblemListFilters) => ['problems', normalizedFilters(filters)] as const,
  problemDetail: (slug: string) => ['problem-detail', slug] as const,
  visualizationSteps: (problemId: string) => ['visualization-steps', problemId] as const,
}

function normalizedFilters(filters: ProblemListFilters): Record<string, string | number> {
  const normalized: Record<string, string | number> = {}
  if (filters.categorySlug !== undefined) {
    normalized.categorySlug = filters.categorySlug
  }
  if (filters.difficulty !== undefined) {
    normalized.difficulty = filters.difficulty
  }
  if (filters.page !== undefined) {
    normalized.page = filters.page
  }
  if (filters.size !== undefined) {
    normalized.size = filters.size
  }
  return normalized
}

export function useCategories() {
  return useQuery({
    queryKey: catalogQueryKeys.categories(),
    queryFn: fetchCategories,
  })
}

export function useProblems(filters: ProblemListFilters = {}) {
  return useQuery({
    queryKey: catalogQueryKeys.problems(filters),
    queryFn: () => fetchProblems(filters),
  })
}

export function useProblemDetail(slug: string) {
  return useQuery({
    queryKey: catalogQueryKeys.problemDetail(slug),
    queryFn: () => fetchProblemDetail(slug),
  })
}

export function useVisualizationSteps(problemId: string) {
  return useQuery({
    queryKey: catalogQueryKeys.visualizationSteps(problemId),
    queryFn: () => fetchVisualizationSteps(problemId),
  })
}
