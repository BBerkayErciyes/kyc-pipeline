import { NavLink, Outlet } from 'react-router'
import { useAuth } from '../auth/useAuth'

export function Layout() {
  const { me, signOut } = useAuth()
  return (
    <>
      <header className="topbar">
        <div className="topbar-inner">
          <span className="brand">KYC Documents</span>
          <nav aria-label="Main">
            <NavLink to="/" end>
              My documents
            </NavLink>
            {me.data?.role === 'ADMIN' && <NavLink to="/reviews">Review queue</NavLink>}
          </nav>
          <div className="account">
            <span className="account-email">{me.data?.email}</span>
            <button type="button" className="button button-small" onClick={signOut}>
              Sign out
            </button>
          </div>
        </div>
      </header>
      <main className="page">
        <Outlet />
      </main>
    </>
  )
}
