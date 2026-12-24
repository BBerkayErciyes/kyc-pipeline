import { useQuery } from '@tanstack/react-query'
import { Link, useLocation } from 'react-router'
import { api } from '../api/client'
import { Empty, ErrorMessage, Loading } from '../components/Feedback'
import { describeReason, formatConfidence, formatDateTime, shortId } from '../format'

export function ReviewQueuePage() {
  const message = (useLocation().state as { message?: string } | null)?.message
  const reviews = useQuery({
    queryKey: ['reviews'],
    queryFn: ({ signal }) => api.reviews(signal),
    refetchInterval: 15_000,
  })

  return (
    <>
      <h1>Review queue</h1>
      <p className="muted">Documents that could not be decided automatically, oldest first.</p>
      {message && (
        <p className="notice notice-success" role="status">
          {message}
        </p>
      )}
      {reviews.isPending && <Loading label="Loading the queue…" />}
      {reviews.isError && <ErrorMessage error={reviews.error} onRetry={() => void reviews.refetch()} />}
      {reviews.data?.length === 0 && (
        <Empty title="Nothing to review">New documents appear here when they need a person to decide.</Empty>
      )}
      {reviews.data && reviews.data.length > 0 && (
        <table className="queue">
          <thead>
            <tr>
              <th scope="col">Document</th>
              <th scope="col">Reason</th>
              <th scope="col">Confidence</th>
              <th scope="col">Uploaded</th>
            </tr>
          </thead>
          <tbody>
            {reviews.data.map((review) => (
              <tr key={review.documentId}>
                <td>
                  <Link to={`/reviews/${review.documentId}`} className="mono">
                    {shortId(review.documentId)}
                  </Link>
                </td>
                <td>{describeReason(review.reason)}</td>
                <td data-label="Confidence">
                  {review.extractedData ? formatConfidence(review.extractedData.confidence) : 'Not read'}
                </td>
                <td data-label="Uploaded">{formatDateTime(review.createdAt)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}
