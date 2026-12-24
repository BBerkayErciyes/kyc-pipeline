import { session } from '../auth/session'
import type { KycDocument, Me, ReviewItem, ReviewOutcome } from './types'

export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

/** Status 0 stands for "no response at all". */
const FALLBACK_MESSAGES: Record<number, string> = {
  0: 'The server cannot be reached. Check your connection and try again.',
  403: 'You do not have access to this.',
  413: 'The file is too large.',
}

async function errorFrom(response: Response): Promise<ApiError> {
  // A proxy or gateway may answer with HTML instead of the API's JSON error.
  const body = await response.json().catch(() => null)
  const message = response.status !== 403 && typeof body?.message === 'string' ? body.message : null
  return new ApiError(
    response.status,
    message ?? FALLBACK_MESSAGES[response.status] ?? 'Something went wrong on the server. Please try again.',
  )
}

async function send(path: string, init: RequestInit = {}): Promise<Response> {
  const token = session.token()
  const headers = new Headers(init.headers)
  if (token) headers.set('Authorization', `Bearer ${token}`)

  let response: Response
  try {
    response = await fetch(new URL(`/api/v1${path}`, window.location.origin), { ...init, headers })
  } catch (error) {
    if (init.signal?.aborted) throw error
    throw new ApiError(0, FALLBACK_MESSAGES[0]!)
  }
  if (response.ok) return response
  // Only end the session that sent this request. The user may have signed in again meanwhile.
  if (response.status === 401 && token && token === session.token()) session.end('expired')
  throw await errorFrom(response)
}

function postJson(path: string, body: unknown): Promise<Response> {
  return send(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
}

async function requestToken(path: string, email: string, password: string): Promise<string> {
  const response = await postJson(path, { email, password })
  return ((await response.json()) as { token: string }).token
}

export const api = {
  login: (email: string, password: string) => requestToken('/auth/authenticate', email, password),
  register: (email: string, password: string) => requestToken('/auth/register', email, password),

  async me(signal?: AbortSignal): Promise<Me> {
    return (await send('/auth/me', { signal })).json()
  },

  async myDocuments(signal?: AbortSignal): Promise<KycDocument[]> {
    return (await send('/kyc/my-documents', { signal })).json()
  },

  async upload(file: File): Promise<void> {
    const form = new FormData()
    form.append('file', file)
    await send('/kyc/upload', { method: 'POST', body: form })
  },

  async reviews(signal?: AbortSignal): Promise<ReviewItem[]> {
    return (await send('/reviews', { signal })).json()
  },

  async review(id: string, signal?: AbortSignal): Promise<ReviewItem> {
    return (await send(`/reviews/${encodeURIComponent(id)}`, { signal })).json()
  },

  /** An img tag cannot send the token, so the image is fetched here. */
  async reviewImage(id: string, signal?: AbortSignal): Promise<Blob> {
    return (await send(`/reviews/${encodeURIComponent(id)}/image`, { signal })).blob()
  },

  async resolveReview(id: string, outcome: ReviewOutcome, note: string): Promise<void> {
    await postJson(`/reviews/${encodeURIComponent(id)}/resolution`, { outcome, note })
  },
}
