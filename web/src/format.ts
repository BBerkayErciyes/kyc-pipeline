import type { DocumentStatus } from './api/types'

const dateTime = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeStyle: 'short' })
// Dates without a time must not shift with the browser's time zone.
const dateOnly = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeZone: 'UTC' })

export const formatDateTime = (value: string) => dateTime.format(new Date(value))
export const formatDate = (value: string) => dateOnly.format(new Date(value))
export const formatConfidence = (value: number) => `${Math.round(value * 100)}%`
export const shortId = (id: string) => id.slice(0, 8)

export const STATUS_LABELS: Record<DocumentStatus, string> = {
  PENDING: 'Waiting',
  PROCESSING: 'Processing',
  MANUAL_REVIEW: 'In review',
  VERIFIED: 'Verified',
  REJECTED: 'Rejected',
}

const REASONS: Record<string, string> = {
  LOW_CONFIDENCE: 'The text could not be read clearly.',
  NO_DOCUMENT_NUMBER: 'No ID number was found in the image.',
  DOCUMENT_EXPIRED: 'The document has expired.',
  INVALID_CHECKSUM: 'The ID number does not pass its checksum.',
  EXPIRY_DATE_NOT_FOUND: 'The expiry date was not found.',
  RETRIES_EXHAUSTED: 'Automatic processing failed several times.',
  FILE_NOT_FOUND: 'The image could not be opened.',
  UNREADABLE_IMAGE: 'The image could not be opened.',
  PROCESSING_TIMEOUT: 'Automatic processing took too long.',
}

export const describeReason = (reason: string | null) =>
  reason === null ? null : (REASONS[reason] ?? 'The document needs a closer look.')
