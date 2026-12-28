import { AxeBuilder } from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'
import { registerVerifyLoginViaApi } from './support'

/**
 * axe a11y pass (P5 unit 4 AC4): zero serious/critical violations on the
 * six pages — landing, login, roadmap, learning, workspace, dashboard.
 *
 * Auth state: the authenticated pages are reached with an API-level
 * register → verify → login (support.ts) and the session is restored by
 * seeding the refresh token into localStorage (decision D4: the access
 * token is memory-only; the app re-hydrates via refresh on load). That
 * keeps this spec self-contained — no storageState file coupling to the
 * journey spec, no UI auth re-driving (recorded in the brief Reply).
 *
 * Moderate/minor counts are reported (logged), not blocking.
 */

/** tokenStore.ts REFRESH_TOKEN_STORAGE_KEY — the app's hydrate contract. */
const REFRESH_TOKEN_STORAGE_KEY = 'leetcode150.refreshToken'

interface AxeViolation {
  id: string
  impact?: string
  nodes: unknown[]
}

interface AxeResults {
  violations: AxeViolation[]
}

async function scan(page: Page, label: string, exclude?: string): Promise<void> {
  const builder = new AxeBuilder({ page })
  if (exclude !== undefined) {
    builder.exclude(exclude)
  }
  const results = (await builder.analyze()) as AxeResults
  const blocking = results.violations.filter(
    (violation) => violation.impact === 'serious' || violation.impact === 'critical',
  )
  const moderate = results.violations.filter((violation) => violation.impact === 'moderate')
  const minor = results.violations.filter((violation) => violation.impact === 'minor')
  console.log(
    `axe [${label}]: ${blocking.length} serious/critical, ` +
      `${moderate.length} moderate, ${minor.length} minor ` +
      `(blocking ids: ${blocking.map((violation) => violation.id).join(', ') || 'none'})`,
  )
  for (const violation of blocking) {
    for (const node of violation.nodes as Array<{ target: unknown[]; failureSummary?: string }>) {
      console.log(
        `axe [${label}] BLOCKING ${violation.id}: target=${JSON.stringify(node.target)} ` +
          `summary=${node.failureSummary ?? ''}`,
      )
    }
  }
  expect(
    blocking.map((violation) => violation.id),
    `${label}: zero serious/critical axe violations`,
  ).toEqual([])
}

test('a11y: zero serious/critical violations across the six pages', async ({
  page,
  context,
  request,
}) => {
  // Public pages first — no session needed.
  await page.goto('/')
  await expect(page.getByRole('banner')).toBeVisible()
  await scan(page, 'landing')

  await page.goto('/login')
  await expect(page.getByRole('heading', { name: 'Log in' })).toBeVisible()
  await scan(page, 'login')

  // Authenticated session via the API (unique user, own MailHog token).
  const session = await registerVerifyLoginViaApi(request, 'a11y')
  // Seed ONLY while empty: refresh tokens ROTATE — the first load exchanges
  // the seeded token for a fresh pair (stored back into localStorage), and
  // re-seeding the original on a later navigation would count as reuse of a
  // rotated token and revoke the whole family (authStore hydrate contract).
  await context.addInitScript(
    ([key, value]) => {
      if (window.localStorage.getItem(key) === null) {
        window.localStorage.setItem(key, value)
      }
    },
    [REFRESH_TOKEN_STORAGE_KEY, session.refreshToken] as const,
  )

  // Roadmap.
  await page.goto('/problems')
  await expect(page.getByRole('heading', { name: 'Problem catalog' })).toBeVisible()
  await expect(page.getByText('150 problems')).toBeVisible()
  await scan(page, 'roadmap')

  // Learning page (guided mode: all sections open, Monaco workspace live).
  await page.goto('/learn/two-sum')
  await expect(page.getByRole('heading', { name: 'Two Sum', level: 1 })).toBeVisible()
  await expect(page.locator('[aria-label="Workspace section"]')).toBeVisible()
  await expect(page.locator('.monaco-editor').first()).toBeVisible({ timeout: 30_000 })
  await scan(page, 'learning')

  // Workspace: same page, scan scoped AROUND the Monaco editor internals
  // (the editor's shadow-DOM-like internals are third-party surface; any
  // violations there are recorded as a deviation in the brief Reply).
  await scan(page, 'workspace', '.monaco-editor')

  // Dashboard.
  await page.goto('/dashboard')
  await expect(page.getByRole('heading', { name: 'Your dashboard' })).toBeVisible()
  await scan(page, 'dashboard')
})
