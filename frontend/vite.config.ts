import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// Dev server proxies /api to the gateway (decision D3): the SPA only ever
// calls relative /api/v1/** paths, so there is no CORS dependency in dev.
// Production serving (nginx + SPA fallback + /api proxy) lands in P5 unit 4.
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    restoreMocks: true,
    // Playwright E2E specs live under e2e/** and run via `npm run test:e2e`
    // (playwright.config.ts) — vitest must never collect them.
    exclude: ['**/node_modules/**', 'dist', 'e2e/**'],
  },
})
