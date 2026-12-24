export type Role = 'USER' | 'ADMIN'

export type DocumentStatus = 'PENDING' | 'PROCESSING' | 'MANUAL_REVIEW' | 'VERIFIED' | 'REJECTED'

export type ReviewOutcome = 'VERIFIED' | 'REJECTED'

export interface Me {
  email: string
  role: Role
}

/** What the OCR worker read. A field is null if it was not found. */
export interface ExtractedData {
  documentNumber: string | null
  dateOfBirth: string | null
  expiryDate: string | null
  confidence: number
}

export interface KycDocument {
  id: string
  status: DocumentStatus
  rejectionReason: string | null
  extractedData: ExtractedData | null
  createdAt: string
}

export interface ReviewItem {
  documentId: string
  reason: string | null
  extractedData: ExtractedData | null
  createdAt: string
}
