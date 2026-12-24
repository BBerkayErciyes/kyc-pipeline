import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { renderApp } from '../test/render'
import { error, meIs, reviewItem, server, TOKEN, url } from '../test/server'

const PATH = `/reviews/${reviewItem.documentId}`

function reviewIsOpen() {
  server.use(
    meIs('ADMIN'),
    http.get(url(PATH), () => HttpResponse.json(reviewItem)),
    http.get(url(`${PATH}/image`), ({ request }) =>
      request.headers.get('Authorization') === `Bearer ${TOKEN}`
        ? new HttpResponse('image', { headers: { 'Content-Type': 'image/png' } })
        : new HttpResponse(null, { status: 401 }),
    ),
  )
}

describe('review queue', () => {
  it('lists open reviews', async () => {
    server.use(
      meIs('ADMIN'),
      http.get(url('/reviews'), () => HttpResponse.json([reviewItem])),
    )
    renderApp('/reviews')
    expect(await screen.findByRole('link', { name: '22222222' })).toHaveAttribute('href', PATH)
    expect(screen.getByText('The text could not be read clearly.')).toBeVisible()
    expect(screen.getByText('42%')).toBeVisible()
  })

  it('has an empty state', async () => {
    server.use(
      meIs('ADMIN'),
      http.get(url('/reviews'), () => HttpResponse.json([])),
    )
    renderApp('/reviews')
    expect(await screen.findByText('Nothing to review')).toBeVisible()
  })

  it('is closed to normal users and does not request any data', async () => {
    // A request to /reviews would fail the test, because it has no handler.
    server.use(meIs('USER'))
    renderApp('/reviews')
    expect(await screen.findByText('Reviewers only')).toBeVisible()
  })
})

describe('review detail', () => {
  it('shows the image and the fields', async () => {
    reviewIsOpen()
    renderApp(PATH)
    expect(await screen.findByRole('img', { name: 'Uploaded ID card' })).toHaveAttribute('src', 'blob:test-image')
    expect(screen.getByText('10000000146')).toBeVisible()
    expect(screen.getByText('31 Jan 1990')).toBeVisible()
    expect(screen.getByText('Not found')).toBeVisible()
  })

  it.each([
    ['Approve', 'VERIFIED', 'approved'],
    ['Reject', 'REJECTED', 'rejected'],
  ])('%s needs a note and returns to the queue', async (button, outcome, word) => {
    reviewIsOpen()
    let sent: unknown
    server.use(
      http.post(url(`${PATH}/resolution`), async ({ request }) => {
        sent = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
      http.get(url('/reviews'), () => HttpResponse.json([])),
    )
    const user = renderApp(PATH)
    expect(await screen.findByRole('button', { name: button })).toBeDisabled()

    await user.type(screen.getByLabelText(/^Note/), ' Checked by hand ')
    await user.click(screen.getByRole('button', { name: button }))

    expect(await screen.findByText(`Document 22222222 was ${word}.`)).toBeVisible()
    expect(sent).toEqual({ outcome, note: 'Checked by hand' })
  })

  it('keeps the note when the decision is refused', async () => {
    reviewIsOpen()
    server.use(
      http.post(url(`${PATH}/resolution`), () => error(409, 'Reviewers cannot decide on their own documents')),
    )
    const user = renderApp(PATH)
    await user.type(await screen.findByLabelText(/^Note/), 'Mine')
    await user.click(screen.getByRole('button', { name: 'Approve' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Reviewers cannot decide on their own documents')
    expect(screen.getByLabelText(/^Note/)).toHaveValue('Mine')
  })

  it('explains that a review is already closed', async () => {
    server.use(
      meIs('ADMIN'),
      http.get(url(PATH), () => error(409, 'Document is not in manual review')),
    )
    renderApp(PATH)
    expect(await screen.findByRole('alert')).toHaveTextContent('Document is not in manual review')
    expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument()
  })
})
