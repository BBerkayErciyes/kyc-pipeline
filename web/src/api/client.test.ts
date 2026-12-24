import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { session } from '../auth/session'
import { error, server, TOKEN, url } from '../test/server'
import { api } from './client'

describe('api client', () => {
  it('sends the token', async () => {
    session.start(TOKEN)
    let header: string | null = null
    server.use(
      http.get(url('/kyc/my-documents'), ({ request }) => {
        header = request.headers.get('Authorization')
        return HttpResponse.json([])
      }),
    )
    await api.myDocuments()
    expect(header).toBe(`Bearer ${TOKEN}`)
  })

  it('ends the session when the token is refused', async () => {
    session.start(TOKEN)
    server.use(http.get(url('/auth/me'), () => new HttpResponse(null, { status: 401 })))
    await expect(api.me()).rejects.toMatchObject({ status: 401 })
    expect(session.token()).toBeNull()
    expect(session.hasExpired()).toBe(true)
  })

  it('does not end a newer session because of an old request', async () => {
    session.start('old')
    server.use(
      http.get(url('/auth/me'), () => {
        session.start('new')
        return new HttpResponse(null, { status: 401 })
      }),
    )
    await expect(api.me()).rejects.toThrow()
    expect(session.token()).toBe('new')
  })

  it('does not treat a wrong password as an expired session', async () => {
    server.use(http.post(url('/auth/authenticate'), () => error(401, 'Invalid email or password')))
    await expect(api.login('a@example.com', 'x')).rejects.toThrow('Invalid email or password')
    expect(session.hasExpired()).toBe(false)
  })

  it('explains errors that do not come from the API', async () => {
    server.use(http.get(url('/reviews'), () => new HttpResponse('<html>Bad gateway</html>', { status: 502 })))
    await expect(api.reviews()).rejects.toThrow('Something went wrong on the server')

    server.use(http.get(url('/reviews'), () => HttpResponse.error()))
    await expect(api.reviews()).rejects.toMatchObject({ status: 0 })
  })
})
