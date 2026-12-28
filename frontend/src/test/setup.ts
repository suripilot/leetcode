import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { notifyManager } from '@tanstack/query-core'
import { afterEach } from 'vitest'

// TanStack Query's default notify scheduler defers React notifications through
// a setTimeout(0). Under vi.useFakeTimers() (poll-loop tests) those deferred
// notifications never land inside the fake-clock act windows, leaving hook
// results stale even though the query cache updated. A synchronous scheduler
// makes every query->observer->React propagation deterministic in tests.
notifyManager.setScheduler((callback) => {
  callback()
})

// Test files replace globalThis.fetch with a mock; keep the real one safe to restore.
const originalFetchDescriptor = Object.getOwnPropertyDescriptor(globalThis, 'fetch')

afterEach(() => {
  cleanup()
  // Token store writes to localStorage; keep tests isolated from each other.
  window.localStorage.clear()
  if (originalFetchDescriptor === undefined) {
    Reflect.deleteProperty(globalThis, 'fetch')
  } else {
    Object.defineProperty(globalThis, 'fetch', originalFetchDescriptor)
  }
})
