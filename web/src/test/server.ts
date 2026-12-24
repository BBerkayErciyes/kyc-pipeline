import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import type { KycDocument, ReviewItem, Role } from '../api/types'

export const TOKEN = 'test-token'
export const url = (path: string) => `*/api/v1${path}`

export const server = setupServer()

export const error = (status: number, message: string) => HttpResponse.json({ message, status }, { status })

export const meIs = (role: Role) =>
  http.get(url('/auth/me'), () => HttpResponse.json({ email: 'person@example.com', role }))

export const kycDocument = (overrides: Partial<KycDocument> = {}): KycDocument => ({
  id: '11111111-0000-0000-0000-000000000000',
  status: 'PROCESSING',
  rejectionReason: null,
  extractedData: null,
  createdAt: '2026-01-31T12:00:00Z',
  ...overrides,
})

export const reviewItem: ReviewItem = {
  documentId: '22222222-0000-0000-0000-000000000000',
  reason: 'LOW_CONFIDENCE',
  extractedData: { documentNumber: '10000000146', dateOfBirth: '1990-01-31', expiryDate: null, confidence: 0.42 },
  createdAt: '2026-01-31T12:00:00Z',
}
