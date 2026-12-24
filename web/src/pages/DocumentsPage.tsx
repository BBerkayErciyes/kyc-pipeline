import { useQuery } from '@tanstack/react-query'
import { api } from '../api/client'
import type { DocumentStatus, KycDocument } from '../api/types'
import { ExtractedFields } from '../components/ExtractedFields'
import { Empty, ErrorMessage, Loading } from '../components/Feedback'
import { StatusBadge } from '../components/StatusBadge'
import { UploadArea } from '../components/UploadArea'
import { describeReason, formatDateTime, shortId } from '../format'

/** Fast while the system works, slower while a person has to decide, off when all is final. */
export function pollInterval(documents: KycDocument[] | undefined): number | false {
  const has = (...statuses: DocumentStatus[]) => documents?.some((document) => statuses.includes(document.status))
  if (has('PENDING', 'PROCESSING')) return 2_000
  if (has('MANUAL_REVIEW')) return 15_000
  return false
}

function explain(document: KycDocument): string {
  switch (document.status) {
    case 'PENDING':
    case 'PROCESSING':
      return 'We are reading the document. This usually takes a few seconds.'
    case 'VERIFIED':
      return 'The document was accepted.'
    case 'MANUAL_REVIEW':
      return `${describeReason(document.rejectionReason) ?? ''} A reviewer will check it.`.trim()
    case 'REJECTED':
      return describeReason(document.rejectionReason) ?? 'The document was not accepted.'
  }
}

export function DocumentsPage() {
  const documents = useQuery({
    queryKey: ['documents'],
    queryFn: ({ signal }) => api.myDocuments(signal),
    refetchInterval: (query) => pollInterval(query.state.data),
  })

  return (
    <>
      <h1>My documents</h1>
      <UploadArea />
      {documents.isPending && <Loading label="Loading documents…" />}
      {documents.isError && <ErrorMessage error={documents.error} onRetry={() => void documents.refetch()} />}
      {documents.data?.length === 0 && (
        <Empty title="No documents yet">Upload a photo of an ID card to see its status here.</Empty>
      )}
      {documents.data && documents.data.length > 0 && (
        <ul className="documents" aria-label="Uploaded documents">
          {documents.data
            .toSorted((a, b) => b.createdAt.localeCompare(a.createdAt))
            .map((document) => (
              <DocumentRow key={document.id} document={document} />
            ))}
        </ul>
      )}
    </>
  )
}

function DocumentRow({ document }: { document: KycDocument }) {
  return (
    <li className="document">
      <div className="document-head">
        <div>
          <h2>
            ID card <span className="muted mono">{shortId(document.id)}</span>
          </h2>
          <p className="muted">Uploaded {formatDateTime(document.createdAt)}</p>
        </div>
        <StatusBadge status={document.status} />
      </div>
      <p>{explain(document)}</p>
      {document.extractedData && (
        <details>
          <summary>What we read</summary>
          <ExtractedFields data={document.extractedData} />
        </details>
      )}
    </li>
  )
}
