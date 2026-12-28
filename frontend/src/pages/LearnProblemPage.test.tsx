import { describe, expect, it, vi } from 'vitest'
import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import LearnProblemPage from './LearnProblemPage'
import twoSumContent from '../test/fixtures/twoSumContent.json'
import twoSumSteps from '../test/fixtures/twoSumSteps.json'
import type { ProblemDetailResponse, PublishedContent } from '../api/types'
import { jsonResponse, problemResponse } from '../test/helpers'
import { renderWithQuery } from '../test/harness'

/**
 * jsdom cannot run Monaco (S3): stub the lazy-loaded editor module so the
 * page tests exercise the real workspace shell (drafts, hints panel,
 * run/submit controls) without monaco-editor. The dedicated
 * WorkspaceSection.test.tsx covers the shell's behavior in depth.
 */
vi.mock('../learning/MonacoEditor', async () => {
  const { createElement } = await import('react')
  return {
    default: () => createElement('div', { 'data-testid': 'monaco-editor-stub' }),
  }
})

/**
 * Learning page (P5-u2 deliverable 4): header fields, every content section
 * rendering from the REAL Two Sum fixture (asserting actual strings: a hint,
 * an approach name, a trace explanation, a comparison summary, a check
 * question), the D7 content-null state, and the 404 state.
 */

const TWO_SUM_ID = '00000002-0000-4000-8000-00000000002c'

const CATEGORY_FIXTURE = [
  {
    id: '00000001-0000-4000-8000-000000000005',
    name: 'Hashmap',
    slug: 'hashmap',
    position: 5,
    problemCount: 9,
  },
]

const TWO_SUM_DETAIL: ProblemDetailResponse = {
  id: TWO_SUM_ID,
  title: 'Two Sum',
  slug: 'two-sum',
  difficulty: 'EASY',
  categoryId: '00000001-0000-4000-8000-000000000005',
  position: 44,
  sourceUrl: 'https://leetcode.com/problems/two-sum/',
  topics: [
    { name: 'Array', slug: 'array' },
    { name: 'Hash Table', slug: 'hash-table' },
  ],
  // resolveJsonModule infers the empty step-1 hashmapState as
  // `{ "2"?: undefined }` (object-literal union normalization). The fixture is
  // byte-faithful live API data, so re-anchor it to the published-content
  // contract rather than bend the production types around a test fixture.
  content: twoSumContent as PublishedContent,
}

function mockFetch(implementation: (url: string, init?: RequestInit) => Promise<Response>) {
  const fetchMock = vi.fn(implementation)
  Object.defineProperty(globalThis, 'fetch', {
    value: fetchMock,
    configurable: true,
    writable: true,
  })
  return fetchMock
}

function mockLearnFetch(detail: ProblemDetailResponse | Response = TWO_SUM_DETAIL) {
  return mockFetch(async (url: string) => {
    if (url.startsWith('/api/v1/categories')) {
      return jsonResponse(200, CATEGORY_FIXTURE)
    }
    if (url.startsWith('/api/v1/visualizations/')) {
      return jsonResponse(200, twoSumSteps)
    }
    // P5-u3b: the progress panel renders for every problem (content-null
    // included) — serve a fresh-user progress row + an empty notes list.
    if (url.startsWith('/api/v1/progress/')) {
      if (url.includes('/notes')) {
        return jsonResponse(200, [])
      }
      const problemId = decodeURIComponent(url.slice('/api/v1/progress/'.length))
      return jsonResponse(200, {
        problemId,
        status: null,
        attempts: 0,
        acceptedCount: 0,
        solvedAt: null,
        lastSubmittedAt: null,
        bookmarked: false,
      })
    }
    if (url.startsWith('/api/v1/problems/')) {
      return detail instanceof Response ? detail : jsonResponse(200, detail)
    }
    throw new Error(`unexpected URL ${url}`)
  })
}

function renderLearn(slug = 'two-sum') {
  return renderWithQuery(
    <Routes>
      <Route path="/learn/:slug" element={<LearnProblemPage />} />
    </Routes>,
    [`/learn/${slug}`],
  )
}

describe('LearnProblemPage — Two Sum (real content fixture)', () => {
  it('renders the header: title, difficulty, topics, sourceUrl, position/category', async () => {
    mockLearnFetch()
    renderLearn()

    expect(await screen.findByRole('heading', { name: 'Two Sum', level: 1 })).toBeInTheDocument()
    expect(screen.getByLabelText('Difficulty Easy')).toBeInTheDocument()
    expect(screen.getByText('Array')).toBeInTheDocument()
    expect(screen.getByText('Hash Table')).toBeInTheDocument()

    const sourceLink = screen.getByRole('link', { name: 'View on LeetCode' })
    expect(sourceLink).toHaveAttribute('href', 'https://leetcode.com/problems/two-sum/')
    expect(sourceLink).toHaveAttribute('target', '_blank')

    expect(screen.getByText(/Problem #44 · Hashmap/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Back to the catalog' })).toHaveAttribute(
      'href',
      '/problems',
    )
  })

  it('section A renders explanation paragraphs and the hints panel (Guided default)', async () => {
    mockLearnFetch()
    renderLearn()

    expect(
      await screen.findByText(/The task: given a list of integers called nums/),
    ).toBeInTheDocument()
    // Hints expanded by default in Guided mode. Section F (workspace) mirrors
    // the same hints panel, so the text legitimately appears twice.
    expect(
      screen.getAllByText(
        'Start with the brute force idea and get it correct before optimizing: two nested loops over all pairs of positions.',
      ),
    ).toHaveLength(2)
    expect(screen.getByRole('button', { name: 'Hide hints' })).toBeInTheDocument()
  })

  it('sections C+D render both approaches with code, language and complexity', async () => {
    mockLearnFetch()
    renderLearn()
    await screen.findByRole('heading', { name: 'Two Sum', level: 1 })

    expect(screen.getByText('Brute force: all pairs')).toBeInTheDocument()
    expect(screen.getByText('One pass with a hashmap')).toBeInTheDocument()
    expect(screen.getAllByText('java').length).toBe(2)

    const bruteCode = screen.getByLabelText('Code for Brute force: all pairs')
    expect(bruteCode.textContent).toContain('for (int i = 0; i < nums.length; i++)')
    expect(screen.getByText('Time O(n^2)')).toBeInTheDocument()
    expect(screen.getByText('Space O(1)')).toBeInTheDocument()
    expect(screen.getByText('Time O(n)')).toBeInTheDocument()
  })

  it('section E renders the execution trace: input, result and the step table', async () => {
    mockLearnFetch()
    renderLearn()
    await screen.findByRole('heading', { name: 'Two Sum', level: 1 })

    expect(screen.getByText('Approach: One pass with a hashmap')).toBeInTheDocument()
    // The trace Input/Result cards (the overline labels are unique to section E;
    // the same JSON also appears in test case G, so scope via the label).
    const inputCard = screen.getByText('Input').parentElement
    expect(inputCard?.querySelector('code')?.textContent).toBe('{"nums":[2,7,11,15],"target":9}')
    const resultCard = screen.getByText('Result').parentElement
    expect(resultCard?.querySelector('code')?.textContent).toBe(
      '{"sum":9,"values":[2,7],"indices":[0,1]}',
    )
    expect(
      screen.getByText(
        'Scan 2. The complement is 9 - 2 = 7. The hashmap is empty, so the lookup misses. Record 2 at position 0.',
      ),
    ).toBeInTheDocument()
    expect(
      screen.getByText(
        'Scan 7. The complement is 9 - 7 = 2, and the hashmap already holds 2 at position 0. The pair is complete: positions [0, 1].',
      ),
    ).toBeInTheDocument()

    const table = screen.getByLabelText('Execution trace steps')
    expect(within(table).getByText('Complement')).toBeInTheDocument()
    expect(within(table).getAllByText('yes').length).toBe(1)
  })

  it('section G renders the read-only test cases with the sandbox copy line', async () => {
    mockLearnFetch()
    renderLearn()
    await screen.findByRole('heading', { name: 'Two Sum', level: 1 })

    expect(screen.getByText('Case tc-visible-1')).toBeInTheDocument()
    expect(screen.getByText('Case tc-visible-2')).toBeInTheDocument()
    expect(screen.getByText('Case tc-visible-3')).toBeInTheDocument()
    expect(
      screen.getByText('2 + 7 = 9, and the values sit at positions 0 and 1.'),
    ).toBeInTheDocument()
    expect(screen.getByText('[1,2]')).toBeInTheDocument()
    expect(screen.getByText(/Hidden test cases run server-side in the sandbox/)).toBeInTheDocument()
  })

  it('section H renders the complexity comparison cards', async () => {
    mockLearnFetch()
    renderLearn()
    await screen.findByRole('heading', { name: 'Two Sum', level: 1 })

    expect(
      screen.getByText(
        'The brute force checks up to n-squared pairs and uses no extra memory. The hashmap approach scans once and answers each complement lookup in constant time, trading at most n hashmap entries for linear time. For this problem the hashmap version is the one to reach for.',
      ),
    ).toBeInTheDocument()
    expect(screen.getByText('Optimized')).toBeInTheDocument()
    expect(screen.getByText('Brute force')).toBeInTheDocument()
    expect(screen.getByText('Time: O(n)')).toBeInTheDocument()
    expect(screen.getByText('Time: O(n^2)')).toBeInTheDocument()
  })

  it('section I renders the knowledge checks with questions and options', async () => {
    mockLearnFetch()
    renderLearn()
    await screen.findByRole('heading', { name: 'Two Sum', level: 1 })

    expect(
      screen.getByText('Why must the hashmap lookup happen before recording the current value?'),
    ).toBeInTheDocument()
    expect(
      screen.getByText('What is the time complexity of the one-pass hashmap approach?'),
    ).toBeInTheDocument()
    expect(screen.getByLabelText('So an element cannot be paired with itself')).toBeInTheDocument()
    expect(
      screen.getByRole('button', {
        name: 'Check answer for: Why must the hashmap lookup happen before recording the current value?',
      }),
    ).toBeDisabled()
  })

  it('section B renders the visualization player at step 1 of 5 with the array-hashmap primitive', async () => {
    mockLearnFetch()
    renderLearn()
    await screen.findByRole('heading', { name: 'Two Sum', level: 1 })

    const player = await screen.findByRole('group', { name: 'Visualization player' })
    expect(within(player).getByText('Step 1 / 5')).toBeInTheDocument()
    // Step 1 is a scan: complement 7 surfaced, position 0 highlighted.
    expect(within(player).getByText(/target 9 - value 2 = 7/)).toBeInTheDocument()
    expect(within(player).getByLabelText('Position 0, value 2, current')).toBeInTheDocument()
  })
})

describe('LearnProblemPage — D7 content-null and 404', () => {
  it('renders metadata + a graceful authored-state for a {content: null} problem', async () => {
    mockLearnFetch({
      id: '00000002-0000-4000-8000-00000000001d',
      title: '3Sum',
      slug: '3sum',
      difficulty: 'MEDIUM',
      categoryId: '00000001-0000-4000-8000-000000000002',
      position: 29,
      sourceUrl: 'https://leetcode.com/problems/3sum/',
      topics: [],
      content: null,
    })
    renderLearn('3sum')

    expect(await screen.findByRole('heading', { name: '3Sum', level: 1 })).toBeInTheDocument()
    expect(screen.getByLabelText('Difficulty Medium')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'View on LeetCode' })).toHaveAttribute(
      'href',
      'https://leetcode.com/problems/3sum/',
    )
    expect(screen.getByText(/Problem #29/)).toBeInTheDocument()

    expect(screen.getByText('Rich content is being authored.')).toBeInTheDocument()
    // Sections A-I and the mode switcher simply do not render (no placeholders).
    expect(screen.queryByRole('heading', { name: 'Explanation' })).not.toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Knowledge checks' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Learning mode')).not.toBeInTheDocument()
    // Navigation out stays healthy.
    expect(screen.getByRole('link', { name: 'Back to the catalog' })).toBeInTheDocument()
  })

  it('renders a not-found state with healthy navigation for a 404 slug', async () => {
    mockLearnFetch(
      problemResponse(404, 'Not Found', 'problem not found: definitely-not-a-real-slug-xyz'),
    )
    renderLearn('definitely-not-a-real-slug-xyz')

    expect(
      await screen.findByText(/No problem exists at "definitely-not-a-real-slug-xyz"/),
    ).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Back to the catalog' })).toHaveAttribute(
      'href',
      '/problems',
    )
  })
})

describe('LearnProblemPage — mode switcher (D6 mapping drives the page)', () => {
  async function renderGuided() {
    mockLearnFetch()
    const result = renderLearn()
    await screen.findByRole('heading', { name: 'Two Sum', level: 1 })
    await screen.findByRole('group', { name: 'Learning mode' })
    return result
  }

  it('defaults to Guided: every section visible in order', async () => {
    await renderGuided()

    const group = screen.getByRole('group', { name: 'Learning mode' })
    expect(within(group).getByRole('button', { name: 'Guided' })).toHaveAttribute(
      'aria-pressed',
      'true',
    )
    const headings = screen
      .getAllByRole('heading', { level: 2 })
      .map((heading) => heading.textContent)
    expect(headings).toEqual([
      'Explanation',
      'Visualization',
      'Approaches',
      'Execution trace',
      'Workspace',
      'Test cases',
      'Complexity comparison',
      'Knowledge checks',
    ])
    expect(window.localStorage.getItem('leetcode150.learningMode:two-sum')).toBeNull()
  })

  it('Interview hides hints and checks, keeps approaches behind a reveal', async () => {
    const user = userEvent.setup()
    await renderGuided()

    await user.click(screen.getByRole('button', { name: 'Interview' }))

    expect(
      screen.queryByText(
        'Start with the brute force idea and get it correct before optimizing: two nested loops over all pairs of positions.',
      ),
    ).not.toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Knowledge checks' })).not.toBeInTheDocument()
    // Approaches collapsed behind the section reveal:
    expect(screen.queryByText('Brute force: all pairs')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reveal Approaches' }))
    expect(screen.getByText('Brute force: all pairs')).toBeInTheDocument()
  })

  it('Challenge puts the checks first and hides approaches entirely', async () => {
    const user = userEvent.setup()
    await renderGuided()

    await user.click(screen.getByRole('button', { name: 'Challenge' }))

    const headings = screen
      .getAllByRole('heading', { level: 2 })
      .map((heading) => heading.textContent)
    expect(headings[0]).toBe('Knowledge checks')
    expect(screen.queryByText('Brute force: all pairs')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Reveal Approaches' })).not.toBeInTheDocument()
    // Hints hidden even when the explanation is revealed:
    await user.click(screen.getByRole('button', { name: 'Reveal Explanation' }))
    expect(
      screen.queryByText(
        'Start with the brute force idea and get it correct before optimizing: two nested loops over all pairs of positions.',
      ),
    ).not.toBeInTheDocument()
  })

  it('Visual puts the (enlarged) visualization first and collapses everything else', async () => {
    const user = userEvent.setup()
    await renderGuided()

    await user.click(screen.getByRole('button', { name: 'Visual' }))

    const headings = screen
      .getAllByRole('heading', { level: 2 })
      .map((heading) => heading.textContent)
    expect(headings[0]).toBe('Visualization')
    const player = screen.getByRole('group', { name: 'Visualization player' })
    // Enlarged rendering: cells grow to h-16 w-16.
    expect(within(player).getByLabelText('Position 0, value 2, current')).toHaveClass('h-16')
    // Everything else collapsed behind reveals:
    expect(screen.getByRole('button', { name: 'Reveal Explanation' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Reveal Knowledge checks' })).toBeInTheDocument()
    expect(screen.queryByText('Brute force: all pairs')).not.toBeInTheDocument()
  })

  it('persists the selection per problem and restores it on remount', async () => {
    const user = userEvent.setup()
    const { unmount } = await renderGuided()

    await user.click(screen.getByRole('button', { name: 'Challenge' }))
    expect(window.localStorage.getItem('leetcode150.learningMode:two-sum')).toBe('challenge')

    // Remount (fresh QueryClient, same localStorage): Challenge is restored.
    unmount()
    renderLearn()
    await screen.findByRole('heading', { name: 'Two Sum', level: 1 })
    const group = await screen.findByRole('group', { name: 'Learning mode' })
    expect(within(group).getByRole('button', { name: 'Challenge' })).toHaveAttribute(
      'aria-pressed',
      'true',
    )
    expect(screen.queryByText('Brute force: all pairs')).not.toBeInTheDocument()
  })
})
