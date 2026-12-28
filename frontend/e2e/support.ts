import { expect, type APIRequestContext } from '@playwright/test'

/**
 * Shared E2E helpers (P5 unit 4): the MailHog verification-token fetch
 * (probe lesson from the 3a/3b gates: JSON-parse /api/v2/messages, match
 * Raw.To against the recipient, regex the 43-char token out of Content.Body)
 * and an API-level register → verify → login helper for the a11y spec.
 */

/** MailHog HTTP API (compose `mailhog`, host port 8025, `full` profile). */
const MAILHOG_MESSAGES_URL = 'http://localhost:8025/api/v2/messages'

/** Verification token shape issued by identity: 43 url-safe characters. */
const TOKEN_PATTERN = /[A-Za-z0-9_-]{43}/

/**
 * Known-good Two Sum SUBMIT payload — the brute-force nested-loop solution
 * from the RUNBOOK Phase 4 probe (verified ACCEPTED against the seeded
 * visible + hidden cases). The judging contract requires `class Solution`
 * with the camelCase-slug method `twoSum`.
 */
export const KNOWN_GOOD_TWO_SUM_CODE = `class Solution {
    public int[] twoSum(int[] nums, int target) {
        for (int i = 0; i < nums.length; i++) {
            for (int j = i + 1; j < nums.length; j++) {
                if (nums[i] + nums[j] == target) {
                    return new int[] { i, j };
                }
            }
        }
        return new int[0];
    }
}
`

interface MailHogRaw {
  To?: unknown
  to?: unknown
}

interface MailHogContent {
  Body?: unknown
  body?: unknown
}

interface MailHogItem {
  Raw?: MailHogRaw
  raw?: MailHogRaw
  Content?: MailHogContent
  content?: MailHogContent
}

interface MailHogResponse {
  items?: MailHogItem[]
  Items?: MailHogItem[]
}

function toText(value: unknown): string {
  return typeof value === 'string' ? value : JSON.stringify(value ?? '')
}

/**
 * Poll MailHog until the verification mail for `email` lands; return the
 * 43-character token from the body. The identity service sends the mail
 * asynchronously, hence the ~1 s polling loop with a 30 s ceiling.
 */
export async function fetchVerificationToken(
  request: APIRequestContext,
  email: string,
): Promise<string> {
  const deadline = Date.now() + 30_000
  for (;;) {
    const response = await request.get(MAILHOG_MESSAGES_URL)
    expect(response.ok(), 'MailHog /api/v2/messages must answer 200').toBeTruthy()
    const body = (await response.json()) as MailHogResponse
    const items = body.items ?? body.Items ?? []
    for (const item of items) {
      const raw: MailHogRaw = item.Raw ?? item.raw ?? {}
      if (!toText(raw.To ?? raw.to ?? '').includes(email)) {
        continue
      }
      const content: MailHogContent = item.Content ?? item.content ?? {}
      const match = TOKEN_PATTERN.exec(toText(content.Body ?? content.body ?? ''))
      if (match !== null) {
        return match[0]
      }
    }
    if (Date.now() >= deadline) {
      throw new Error(`No verification token for ${email} arrived in MailHog within 30 s`)
    }
    await new Promise((resolve) => setTimeout(resolve, 1000))
  }
}

export interface ApiSession {
  email: string
  password: string
  displayName: string
  refreshToken: string
}

/**
 * API-level register → verify → login through the same-origin proxy the SPA
 * uses (:3000 → gateway). Used by the a11y spec to reach the authenticated
 * pages without re-driving the UI auth journey (recorded in the brief Reply).
 */
export async function registerVerifyLoginViaApi(
  request: APIRequestContext,
  purpose: string,
): Promise<ApiSession> {
  const stamp = Date.now().toString(36)
  const email = `e2e-${purpose}-${stamp}@leetcode150.dev`
  const password = 'E2e-Passw0rd!2026'
  const displayName = `E2E ${purpose} user`

  const registerResponse = await request.post('/api/v1/auth/register', {
    data: { email, displayName, password },
  })
  expect(registerResponse.status(), 'register must answer 201').toBe(201)

  const token = await fetchVerificationToken(request, email)
  const verifyResponse = await request.post(
    `/api/v1/auth/verify-email?token=${encodeURIComponent(token)}`,
  )
  expect(verifyResponse.status(), 'verify-email must answer 204').toBe(204)

  const loginResponse = await request.post('/api/v1/auth/login', {
    data: { email, password },
  })
  expect(loginResponse.status(), 'login must answer 200').toBe(200)
  const auth = (await loginResponse.json()) as { refreshToken: string }
  return { email, password, displayName, refreshToken: auth.refreshToken }
}
