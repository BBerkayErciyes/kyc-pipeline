import { Navigate, Outlet, useLocation } from 'react-router'
import { Empty, ErrorMessage, Loading } from '../components/Feedback'
import { useAuth } from './useAuth'

export function RequireSignIn() {
  const { signedIn } = useAuth()
  const location = useLocation()
  return signedIn ? <Outlet /> : <Navigate to="/login" replace state={{ from: location.pathname }} />
}

/** Hides the pages. The server enforces the role on every request. */
export function RequireAdmin() {
  const { me } = useAuth()
  if (me.isPending) return <Loading label="Loading your account…" />
  if (me.isError) return <ErrorMessage error={me.error} onRetry={() => void me.refetch()} />
  if (me.data.role !== 'ADMIN') {
    return <Empty title="Reviewers only">Your account does not have access to the review queue.</Empty>
  }
  return <Outlet />
}
