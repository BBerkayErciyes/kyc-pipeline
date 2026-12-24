import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { expect, it } from 'vitest'
import { session } from '../auth/session'
import { renderApp } from '../test/render'
import { error, meIs, reviewItem, server, TOKEN, url } from '../test/server'

async function submit(user: ReturnType<typeof renderApp>, button: string) {
  await user.type(screen.getByLabelText('Email'), 'person@example.com')
  await user.type(screen.getByLabelText(/^Password/), 'synthetic-pw')
  await user.click(screen.getByRole('button', { name: button }))
}

it('signs in and returns to the requested page', async () => {
  server.use(
    http.post(url('/auth/authenticate'), async ({ request }) => {
      expect(await request.json()).toEqual({ email: 'person@example.com', password: 'synthetic-pw' })
      return HttpResponse.json({ token: TOKEN })
    }),
    meIs('ADMIN'),
    http.get(url('/reviews'), () => HttpResponse.json([reviewItem])),
  )
  const user = renderApp('/reviews', { signedIn: false })
  await submit(user, 'Sign in')

  expect(await screen.findByRole('heading', { name: 'Review queue' })).toBeVisible()
  expect(session.token()).toBe(TOKEN)
})

it('shows why signing in failed', async () => {
  server.use(http.post(url('/auth/authenticate'), () => error(401, 'Invalid email or password')))
  const user = renderApp('/login', { signedIn: false })
  await submit(user, 'Sign in')
  expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password')
})

it('registers a new account and signs out again', async () => {
  server.use(
    http.post(url('/auth/register'), () => HttpResponse.json({ token: TOKEN })),
    meIs('USER'),
    http.get(url('/kyc/my-documents'), () => HttpResponse.json([])),
  )
  const user = renderApp('/login', { signedIn: false })
  await user.click(screen.getByRole('link', { name: 'Create one' }))
  await submit(user, 'Create account')
  expect(await screen.findByText('person@example.com')).toBeVisible()

  await user.click(screen.getByRole('button', { name: 'Sign out' }))
  expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeVisible()
  expect(session.token()).toBeNull()
})

it('explains an expired session', async () => {
  server.use(
    http.get(url('/auth/me'), () => new HttpResponse(null, { status: 401 })),
    http.get(url('/kyc/my-documents'), () => new HttpResponse(null, { status: 401 })),
  )
  renderApp('/')
  expect(await screen.findByText('Your session has ended. Please sign in again.')).toBeVisible()
})
