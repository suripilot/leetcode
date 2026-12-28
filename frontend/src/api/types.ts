// API DTO shapes — bound to the identity/auth contract verified in the P5
// umbrella audit (docs/briefs/P5-frontend.md § API shapes) and the catalog/
// learning/visualization shapes probed live for the P5-u2 brief
// (docs/briefs/P5-u2-catalog-learning.md § Verified API facts). Keep in sync
// with the backend records; never widen these with `any`.

export interface RegisterRequest {
  email: string
  displayName: string
  password: string
}

export interface RegisterResponse {
  userId: string
  email: string
}

export interface LoginRequest {
  email: string
  password: string
}

export interface RefreshRequest {
  refreshToken: string
}

/** `AuthResponse` from the identity service (login + refresh share this shape). */
export interface AuthResponse {
  userId: string
  email: string
  displayName: string
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresInSeconds: number
  roles: string[]
}

/** RFC 7807 problem details. Spring sends all five keys; parse defensively. */
export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  instance?: string
}

// --- Catalog (learning service) ------------------------------------------------

export type ProblemDifficulty = 'EASY' | 'MEDIUM' | 'HARD'

export interface Category {
  id: string
  name: string
  slug: string
  position: number
  problemCount: number
}

export interface ProblemSummary {
  id: string
  title: string
  slug: string
  difficulty: ProblemDifficulty
  categoryId: string
  position: number
}

/**
 * Flat pagination envelope (NOT Spring's Page): the learning service returns
 * `{content, page, size, totalElements, totalPages}` directly.
 */
export interface PageResponse<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

/** Query filters for the problems list; undefined entries are omitted. */
export interface ProblemListFilters {
  categorySlug?: string
  difficulty?: ProblemDifficulty
  page?: number
  size?: number
}

export interface Topic {
  name: string
  slug: string
}

export interface ProblemDetailResponse {
  id: string
  title: string
  slug: string
  difficulty: ProblemDifficulty
  categoryId: string
  position: number
  sourceUrl: string
  topics: Topic[]
  /** Two Sum only for now; the other 149 problems carry null until Phase 7 (D7). */
  content: PublishedContent | null
}

// --- Published content (rich learning sections) ---------------------------------

/** Arbitrary JSON value — test-case input/expected output and trace input/result. */
export type JsonValue =
  string | number | boolean | null | JsonValue[] | { [key: string]: JsonValue }

/** Section A — beginner explanation. */
export interface ExplanationContent {
  hints: string[]
  paragraphs: string[]
}

/** Sections C/D — one approach: prose + code + complexity. */
export interface ApproachContent {
  name: string
  description: string
  language: string
  code: string
  notes: string
  timeComplexity: string
  spaceComplexity: string
}

/** Section E — one step of the execution trace. */
export interface TraceStepContent {
  step: number
  index: number
  value: number
  complement: number
  hit: boolean
  hashmapState: Record<string, number>
  explanation: string
}

export interface ExecutionTraceContent {
  approach: string
  input: JsonValue
  result: JsonValue
  steps: TraceStepContent[]
}

export interface ComplexityPair {
  time: string
  space: string
}

/** Section H — Big-O comparison. */
export interface ComplexityComparisonContent {
  summary: string
  optimized: ComplexityPair
  bruteForce: ComplexityPair
}

/** Section I — knowledge check (graded client-side per D6). */
export interface KnowledgeCheckContent {
  id: string
  question: string
  options: string[]
  answerIndex: number
  feedback: string
}

/** Section B entry point — which primitive + where the steps live. */
export interface VisualizationRefContent {
  problemId: string
  primitiveId: string
  primitiveName: string
  stepsEndpoint: string
}

/** Section G — visible test case (hidden cases never appear in content). */
export interface TestCaseContent {
  id: string
  input: JsonValue
  hidden: boolean
  explanation: string
  expectedOutput: JsonValue
}

/** The rich content payload of a published problem (Two Sum, version 1). */
export interface PublishedContent {
  version: number
  explanation: ExplanationContent
  approaches: ApproachContent[]
  executionTrace: ExecutionTraceContent
  complexityComparison: ComplexityComparisonContent
  testCases: TestCaseContent[]
  knowledgeChecks: KnowledgeCheckContent[]
  visualization: VisualizationRefContent
}

// --- Visualization service -------------------------------------------------------

/**
 * One visualization step: an action/target vocabulary plus an action-specific
 * data payload. Renderers narrow `data` per primitive (see
 * src/visualization/primitives.ts).
 */
export interface VisualizationStep {
  action: string
  target: string
  data: Record<string, unknown>
}

export interface VisualizationStepsResponse {
  problemId: string
  primitive: string
  version: number
  steps: VisualizationStep[]
}

// --- Execution (run/submit/judging) — P4 contract, audited live for the
// P5-u3 brief (docs/briefs/P5-u3-workspace-dashboard.md § Verified API facts).

export type SubmissionMode = 'RUN' | 'SUBMIT'

export type SubmissionStatus = 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED'

export type JudgingVerdict =
  'ACCEPTED' | 'WRONG_ANSWER' | 'COMPILE_ERROR' | 'TIME_LIMIT_EXCEEDED' | 'RUNTIME_ERROR'

/** Body of POST /api/v1/submissions and POST /api/v1/executions (Java only in P5). */
export interface SubmissionRequestBody {
  problemId: string
  language: string
  code: string
}

/**
 * 202 acceptance — the field is `submissionId` on BOTH endpoints (the RUN
 * endpoint returns `submissionId`, not `executionId`; RUNBOOK-documented).
 */
export interface SubmissionAcceptedResponse {
  submissionId: string
  status: string
}

/** One visible test case verdict row; hidden cases never appear. */
export interface VisibleTestResult {
  id: string
  passed: boolean
  actualOutput: JsonValue
  expectedOutput: JsonValue
}

/**
 * GET /api/v1/submissions/{id} and /api/v1/executions/{id} result envelope.
 * The result fields (verdict, visibleTests, message, executionTimeMs,
 * completedAt) are null while QUEUED/RUNNING. FAILED = infrastructure
 * failure: no verdict, `message` set.
 */
export interface SubmissionResultResponse {
  submissionId: string
  problemId: string
  language: string
  mode: SubmissionMode
  status: SubmissionStatus
  /** Set iff status is COMPLETED. */
  verdict: JudgingVerdict | null
  visibleTests: VisibleTestResult[] | null
  message: string | null
  executionTimeMs: number | null
  createdAt: string
  completedAt: string | null
}

// --- Progress (summary / per-problem / bookmarks / notes) -----------------------

export interface ProgressSummary {
  solvedCount: number
  attemptedCount: number
  currentStreak: number
  longestStreak: number
  /** LocalDate or null (a no-activity user gets zeros + null). */
  lastActiveDate: string | null
}

export type ProblemStatus = 'ATTEMPTED' | 'SOLVED'

/**
 * GET /api/v1/progress/{problemId} — `status` is null when never attempted
 * (200, NOT 404); SOLVED is sticky.
 */
export interface ProblemProgress {
  problemId: string
  status: ProblemStatus | null
  attempts: number
  acceptedCount: number
  solvedAt: string | null
  lastSubmittedAt: string | null
  bookmarked: boolean
}

/** POST /api/v1/progress/{problemId}/bookmark -> 200 (idempotent upsert). */
export interface BookmarkResponse {
  problemId: string
  bookmarked: boolean
}

/** A caller-owned note; the identifier field is `noteId` (NOT `id`). */
export interface Note {
  noteId: string
  problemId: string
  body: string
  createdAt: string
  updatedAt: string
}
