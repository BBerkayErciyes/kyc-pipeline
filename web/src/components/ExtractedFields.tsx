import type { ExtractedData } from '../api/types'
import { formatConfidence, formatDate } from '../format'

export function ExtractedFields({ data }: { data: ExtractedData | null }) {
  if (!data) return <p className="muted">No data was read from this document.</p>

  const fields: [string, string | null][] = [
    ['ID number', data.documentNumber],
    ['Date of birth', data.dateOfBirth && formatDate(data.dateOfBirth)],
    ['Valid until', data.expiryDate && formatDate(data.expiryDate)],
    ['Reading confidence', formatConfidence(data.confidence)],
  ]
  return (
    <dl className="fields">
      {fields.map(([label, value]) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd className={value ? undefined : 'muted'}>{value ?? 'Not found'}</dd>
        </div>
      ))}
    </dl>
  )
}
