import { expect, test } from '@playwright/test'
import { KNOWN_GOOD_TWO_SUM_CODE, fetchVerificationToken } from './support'

/**
 * The full Two Sum journey (P5 unit 4 AC3) against the compose-served
 * frontend at :3000: register → MailHog token (fetched from the test) →
 * verify → login → roadmap → learn → visualization controls → RUN a wrong
 * answer → SUBMIT the known-good payload → ACCEPTED → dashboard solved delta.
 *
 * Selectors are the app's own accessible names (aria-labels/roles) — no
 * CSS-structure coupling. The Two Sum problem id is never referenced here:
 * the UI resolves it from the catalog by slug, exactly like the app does.
 */

/** The eight published content section cards (guided mode = all open). */
const SECTION_LABELS = [
  'Explanation section',
  'Visualization section',
  'Approaches section',
  'Execution trace section',
  'Workspace section',
  'Test cases section',
  'Complexity comparison section',
  'Knowledge checks section',
]

test('full Two Sum journey: register → verify → login → roadmap → learn → RUN wrong → SUBMIT accepted → dashboard delta', async ({
  page,
  request,
  context,
}) => {
  const stamp = Date.now().toString(36)
  const email = `e2e-journey-${stamp}@leetcode150.dev`
  const password = 'E2e-Journey-Passw0rd!2026'
  const displayName = 'E2E Journey'

  // --- 1. Register through the UI (body REQUIRES displayName) --------------
  await page.goto('/register')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Display name').fill(displayName)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByText('Check your email')).toBeVisible()

  // --- 2. Verification token: MailHog API fetched from the test ------------
  const token = await fetchVerificationToken(request, email)
  expect(token).toMatch(/^[A-Za-z0-9_-]{43}$/)

  // --- 3. Verify through the UI paste flow ---------------------------------
  // MUI Button component={RouterLink} renders an <a>, not a <button>.
  await page.getByRole('link', { name: /I have the token/ }).click()
  await expect(page).toHaveURL(/\/verify-email$/)
  await page.getByLabel('Verification token').fill(token)
  await page.getByRole('button', { name: 'Verify email' }).click()
  await expect(page.getByText('Email verified')).toBeVisible()

  // --- 4. Login through the UI ---------------------------------------------
  await page.getByRole('link', { name: /Go to log in/ }).click()
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByRole('heading', { name: 'Your dashboard' })).toBeVisible()

  // Fresh account: the solved counter starts at zero (delta baseline).
  const solvedCard = page
    .locator('[aria-label="Progress summary"] > div')
    .filter({ has: page.getByText('Solved', { exact: true }) })
  await expect(solvedCard).toContainText('0')

  // --- 5. Roadmap renders: categories + the 150-problem count --------------
  await page.goto('/problems')
  await expect(page.getByRole('heading', { name: 'Problem catalog' })).toBeVisible()
  await expect(page.getByText('150 problems')).toBeVisible()
  // Non-form aria-label boxes: attribute selectors (getByLabel is for
  // form controls only).
  const categories = page.locator('[aria-label="Problem categories"]')
  await expect(categories).toContainText('All categories')
  await expect(categories.getByText(/\(\d+\)/).first()).toBeVisible()

  // Open Two Sum from the catalog row (position #1 — page 0). exact: true —
  // the default substring match also hits "Two Sum II - Input Array Is
  // Sorted" (strict-mode violation otherwise).
  await page.getByRole('link', { name: 'Two Sum', exact: true }).click()

  // --- 6. Learning page: header + all eight content sections ---------------
  await expect(page).toHaveURL(/\/learn\/two-sum$/)
  await expect(page.getByRole('heading', { name: 'Two Sum', level: 1 })).toBeVisible()
  for (const label of SECTION_LABELS) {
    await expect(page.locator(`[aria-label="${label}"]`)).toBeVisible()
  }

  // --- 7. Visualization step controls work ---------------------------------
  const player = page.getByRole('group', { name: 'Visualization player' })
  const stepPosition = player.locator('[aria-label="Step position"]')
  await expect(player).toBeVisible()
  await expect(stepPosition).toHaveText(/^Step 1 \/ [1-9]\d*$/)
  await player.getByRole('button', { name: 'Next step' }).click()
  await expect(stepPosition).toHaveText(/^Step 2 \/ /)
  await player.getByRole('button', { name: 'Previous step' }).click()
  await expect(stepPosition).toHaveText(/^Step 1 \/ /)
  await player.getByRole('button', { name: 'Play visualization' }).click()
  await expect(stepPosition).toHaveText(/^Step 2/, { timeout: 5000 })
  await player.getByRole('button', { name: 'Pause playback' }).click()

  // --- 8. Workspace: RUN the starter (wrong answer) → WRONG_ANSWER ---------
  const editor = page.locator('.monaco-editor').first()
  await expect(editor).toBeVisible({ timeout: 30_000 })
  // The starter template returns { 0, 0 } — wrong on the seeded visible
  // cases, so a plain RUN must land COMPLETED + WRONG_ANSWER.
  await page.getByRole('button', { name: 'Run code' }).click()
  await expect(page.locator('[aria-label="Verdict WRONG_ANSWER"]')).toBeVisible({
    timeout: 60_000,
  })

  // --- 9. SUBMIT the known-good payload → ACCEPTED --------------------------
  await context.grantPermissions(['clipboard-read', 'clipboard-write'])
  await editor.click()
  await page.keyboard.press('ControlOrMeta+a')
  await page.evaluate((code) => navigator.clipboard.writeText(code), KNOWN_GOOD_TWO_SUM_CODE)
  await page.keyboard.press('ControlOrMeta+v')
  // The paste landed in the Monaco model (React state follows onDidChange).
  await expect(page.locator('.monaco-editor .view-lines')).toContainText(
    'nums[i] + nums[j] == target',
  )
  await page.getByRole('button', { name: 'Submit for judging' }).click()
  // Judging takes seconds; the UI polls ~2.5 s with a ~120 s ceiling.
  await expect(page.locator('[aria-label="Verdict ACCEPTED"]')).toBeVisible({
    timeout: 120_000,
  })

  // --- 10. Dashboard shows the solved delta ---------------------------------
  // The progress consumer applies the submission event asynchronously, so
  // poll the summary with short reloads instead of trusting one fetch.
  let solvedDeltaVisible = false
  for (let attempt = 0; attempt < 10 && !solvedDeltaVisible; attempt += 1) {
    await page.goto('/dashboard')
    await expect(page.getByRole('heading', { name: 'Your dashboard' })).toBeVisible()
    try {
      await expect(solvedCard).toContainText('1', { timeout: 3000 })
      solvedDeltaVisible = true
    } catch {
      await page.waitForTimeout(2000)
    }
  }
  expect(solvedDeltaVisible, 'the solved summary card must reach 1').toBeTruthy()

  // Two Sum state card flips to solved.
  await expect(page.locator('[aria-label="Two Sum progress"]')).toContainText('Solved')

  // Submission history: the RUN (Wrong Answer) and the SUBMIT (Accepted).
  const history = page.locator('[aria-label="Submission history"]')
  await expect(history).toBeVisible({ timeout: 30_000 })
  const submitRow = history
    .getByRole('row')
    .filter({ hasText: 'Two Sum' })
    .filter({ hasText: 'SUBMIT' })
  await expect(submitRow).toContainText('Accepted')
  const runRow = history.getByRole('row').filter({ hasText: 'Two Sum' }).filter({ hasText: 'RUN' })
  await expect(runRow).toContainText('Wrong Answer')
})
