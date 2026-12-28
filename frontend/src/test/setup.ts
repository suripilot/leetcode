import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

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
