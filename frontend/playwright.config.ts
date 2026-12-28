import { defineConfig } from '@playwright/test'

/**
 * Playwright E2E config (P5 unit 4). The target is the COMPOSE-served
 * frontend at http://localhost:3000 (nginx: SPA fallback + /api proxy to
 * the gateway) — not the vite dev server. Prereqs: the full stack plus the
 * `web` service up (`docker compose --profile full up -d --build web` from
 * deploy/), and `npx playwright install chromium` once per machine.
 *
 * workers 1 / retries 0 (brief): the journey is stateful (one user, one
 * submission flow) and flakiness must surface, not hide. The generous
 * per-assertion timeouts live in the specs — judging alone can take ~120 s.
 */
export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [['list']],
  timeout: 300_000,
  expect: {
    timeout: 10_000,
  },
  use: {
    baseURL: 'http://localhost:3000',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    {
      name: 'chromium',
      use: { browserName: 'chromium' },
    },
  ],
})
