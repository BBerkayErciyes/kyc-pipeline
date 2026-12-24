import { useMutation } from '@tanstack/react-query'
import type { FormEvent } from 'react'
import { Link, Navigate, useLocation } from 'react-router'
import { api } from '../api/client'
import { session } from '../auth/session'
import { useAuth } from '../auth/useAuth'
import { ErrorMessage } from '../components/Feedback'

const TEXT = {
  login: {
    title: 'Sign in',
    busy: 'Signing in…',
    other: { to: '/register', question: 'No account yet?', label: 'Create one' },
  },
  register: {
    title: 'Create account',
    busy: 'Creating account…',
    other: { to: '/login', question: 'Already have an account?', label: 'Sign in' },
  },
}

export function SignInPage({ mode }: { mode: 'login' | 'register' }) {
  const { signedIn, signIn } = useAuth()
  const location = useLocation()
  const text = TEXT[mode]
  const submit = useMutation({
    mutationFn: ({ email, password }: { email: string; password: string }) => api[mode](email, password),
    onSuccess: signIn,
  })

  if (signedIn) {
    const from = (location.state as { from?: string } | null)?.from
    return <Navigate to={from ?? '/'} replace />
  }

  function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    submit.mutate({ email: String(form.get('email')).trim(), password: String(form.get('password')) })
  }

  return (
    <main className="sign-in">
      <div className="sign-in-card">
        <p className="brand">KYC Documents</p>
        <h1>{text.title}</h1>
        {session.hasExpired() && !submit.isError && (
          <p className="notice" role="status">
            Your session has ended. Please sign in again.
          </p>
        )}
        {submit.isError && <ErrorMessage error={submit.error} />}
        <form onSubmit={onSubmit}>
          <label>
            Email
            <input name="email" type="email" autoComplete="username" required />
          </label>
          <label>
            Password
            <input
              name="password"
              type="password"
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
              minLength={mode === 'register' ? 6 : undefined}
              required
            />
            {mode === 'register' && <span className="hint">At least 6 characters</span>}
          </label>
          <button type="submit" className="button button-primary" disabled={submit.isPending}>
            {submit.isPending ? text.busy : text.title}
          </button>
        </form>
        <p className="muted">
          {text.other.question} <Link to={text.other.to}>{text.other.label}</Link>
        </p>
      </div>
      <p className="muted sign-in-footer">Demo system. Use synthetic documents only.</p>
    </main>
  )
}
