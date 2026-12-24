import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { api } from '../api/client'
import type { ReviewOutcome } from '../api/types'
import { ExtractedFields } from '../components/ExtractedFields'
import { ErrorMessage, Loading } from '../components/Feedback'
import { describeReason, formatDateTime, shortId } from '../format'

export function ReviewDetailPage() {
  const { documentId = '' } = useParams()
  const review = useQuery({
    queryKey: ['reviews', documentId],
    queryFn: ({ signal }) => api.review(documentId, signal),
  })

  return (
    <>
      <p>
        <Link to="/reviews">Back to review queue</Link>
      </p>
      <h1>
        Review <span className="mono">{shortId(documentId)}</span>
      </h1>
      {review.isPending && <Loading label="Loading the document…" />}
      {review.isError && <ErrorMessage error={review.error} />}
      {review.data && (
        <>
          <p className="muted">Uploaded {formatDateTime(review.data.createdAt)}</p>
          <div className="review">
            <ReviewImage documentId={documentId} />
            <div className="review-side">
              <section className="panel">
                <h2>Why it is here</h2>
                <p>{describeReason(review.data.reason)}</p>
              </section>
              <section className="panel">
                <h2>What was read</h2>
                <ExtractedFields data={review.data.extractedData} />
              </section>
              <DecisionForm documentId={documentId} />
            </div>
          </div>
        </>
      )}
    </>
  )
}

function ReviewImage({ documentId }: { documentId: string }) {
  const image = useQuery({
    queryKey: ['review-image', documentId],
    queryFn: ({ signal }) => api.reviewImage(documentId, signal),
    staleTime: Infinity,
    // Do not keep identity documents in memory after leaving the page.
    gcTime: 0,
  })
  const url = useObjectUrl(image.data)

  return (
    <section className="panel review-image" aria-label="Document image">
      {image.isPending && <Loading label="Loading the image…" />}
      {image.isError && <ErrorMessage error={image.error} onRetry={() => void image.refetch()} />}
      {url && (
        <a href={url} target="_blank" rel="noreferrer" title="Open at full size">
          <img src={url} alt="Uploaded ID card" />
        </a>
      )}
    </section>
  )
}

function useObjectUrl(blob: Blob | undefined): string | null {
  const [url, setUrl] = useState<string | null>(null)
  useEffect(() => {
    if (!blob) return
    const created = URL.createObjectURL(blob)
    // eslint-disable-next-line react-hooks/set-state-in-effect -- the URL must be created and revoked together
    setUrl(created)
    return () => {
      URL.revokeObjectURL(created)
      setUrl(null)
    }
  }, [blob])
  return url
}

function DecisionForm({ documentId }: { documentId: string }) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const [note, setNote] = useState('')
  const decide = useMutation({
    mutationFn: (outcome: ReviewOutcome) => api.resolveReview(documentId, outcome, note.trim()),
    onSuccess: async (_, outcome) => {
      const message = `Document ${shortId(documentId)} was ${outcome === 'VERIFIED' ? 'approved' : 'rejected'}.`
      await navigate('/reviews', { state: { message } })
      queryClient.removeQueries({ queryKey: ['reviews', documentId] })
      await queryClient.invalidateQueries({ queryKey: ['reviews'] })
    },
  })
  const disabled = decide.isPending || note.trim() === ''

  return (
    <form className="panel" onSubmit={(event) => event.preventDefault()}>
      <h2>Your decision</h2>
      <label>
        Note
        <textarea
          value={note}
          onChange={(event) => setNote(event.target.value)}
          maxLength={500}
          rows={3}
          aria-describedby="note-hint"
        />
        <span className="hint" id="note-hint">
          Required. Say what you checked. A decision cannot be changed later.
        </span>
      </label>
      {decide.isError && <ErrorMessage error={decide.error} />}
      <div className="actions">
        <button type="button" className="button button-primary" disabled={disabled} onClick={() => decide.mutate('VERIFIED')}>
          Approve
        </button>
        <button type="button" className="button button-danger" disabled={disabled} onClick={() => decide.mutate('REJECTED')}>
          Reject
        </button>
      </div>
    </form>
  )
}
