import { QueryClient } from '@tanstack/react-query'
import { ApiError } from './api/client'

/** Retries only what can fix itself: no connection or a server error. */
export function shouldRetry(failures: number, error: Error): boolean {
  const temporary = error instanceof ApiError && (error.status === 0 || error.status >= 500)
  return temporary && failures < 2
}

export const createQueryClient = () => new QueryClient({ defaultOptions: { queries: { retry: shouldRetry } } })
