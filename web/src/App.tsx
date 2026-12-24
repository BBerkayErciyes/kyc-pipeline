import { Link, Route, Routes } from 'react-router'
import { RequireAdmin, RequireSignIn } from './auth/guards'
import { Empty } from './components/Feedback'
import { Layout } from './components/Layout'
import { DocumentsPage } from './pages/DocumentsPage'
import { ReviewDetailPage } from './pages/ReviewDetailPage'
import { ReviewQueuePage } from './pages/ReviewQueuePage'
import { SignInPage } from './pages/SignInPage'

export function App() {
  return (
    <Routes>
      {/* The keys reset the form when switching between the two pages. */}
      <Route path="/login" element={<SignInPage key="login" mode="login" />} />
      <Route path="/register" element={<SignInPage key="register" mode="register" />} />
      <Route element={<RequireSignIn />}>
        <Route element={<Layout />}>
          <Route index element={<DocumentsPage />} />
          <Route element={<RequireAdmin />}>
            <Route path="/reviews" element={<ReviewQueuePage />} />
            <Route path="/reviews/:documentId" element={<ReviewDetailPage />} />
          </Route>
          <Route
            path="*"
            element={
              <Empty title="Page not found">
                <Link to="/">Go to my documents</Link>
              </Empty>
            }
          />
        </Route>
      </Route>
    </Routes>
  )
}
