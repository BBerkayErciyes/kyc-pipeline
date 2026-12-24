import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterAll, afterEach, beforeAll } from 'vitest'
import { session } from '../auth/session'
import { server } from './server'

// Not implemented by jsdom.
URL.createObjectURL = () => 'blob:test-image'
URL.revokeObjectURL = () => {}

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  cleanup()
  server.resetHandlers()
  session.end('signed-out')
})
afterAll(() => server.close())
