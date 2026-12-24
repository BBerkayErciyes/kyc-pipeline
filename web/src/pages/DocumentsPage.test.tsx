import { fireEvent, screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { beforeEach, describe, expect, it } from 'vitest'
import type { KycDocument } from '../api/types'
import { renderApp } from '../test/render'
import { error, kycDocument, meIs, server, url } from '../test/server'
import { pollInterval } from './DocumentsPage'

const image = (name = 'specimen.png', type = 'image/png') => new File(['synthetic'], name, { type })

function documentsAre(...responses: KycDocument[][]) {
  let call = 0
  server.use(
    http.get(url('/kyc/my-documents'), () => HttpResponse.json(responses[Math.min(call++, responses.length - 1)])),
  )
}

beforeEach(() => server.use(meIs('USER')))

describe('document list', () => {
  it('has an empty state and no link to the review queue', async () => {
    documentsAre([])
    renderApp('/')
    expect(await screen.findByText('No documents yet')).toBeVisible()
    expect(await screen.findByText('person@example.com')).toBeVisible()
    expect(screen.queryByRole('link', { name: 'Review queue' })).not.toBeInTheDocument()
  })

  it('updates the status without a reload', async () => {
    documentsAre([kycDocument()], [kycDocument({ status: 'REJECTED', rejectionReason: 'DOCUMENT_EXPIRED' })])
    renderApp('/')
    expect(await screen.findByText('Processing')).toBeVisible()
    expect(await screen.findByText('Rejected', {}, { timeout: 4_000 })).toBeVisible()
    expect(screen.getByText('The document has expired.')).toBeVisible()
  })

  it('shows the newest document first', async () => {
    documentsAre([
      kycDocument({ id: 'aaaaaaaa-0', status: 'VERIFIED', createdAt: '2026-01-01T10:00:00Z' }),
      kycDocument({ id: 'bbbbbbbb-0', status: 'VERIFIED', createdAt: '2026-01-02T10:00:00Z' }),
    ])
    renderApp('/')
    const rows = within(await screen.findByRole('list', { name: 'Uploaded documents' })).getAllByRole('heading')
    expect(rows.map((row) => row.textContent)).toEqual(['ID card bbbbbbbb', 'ID card aaaaaaaa'])
  })

  it('offers a retry after an error', async () => {
    server.use(http.get(url('/kyc/my-documents'), () => error(400, 'Not today')))
    const user = renderApp('/')
    expect(await screen.findByRole('alert')).toHaveTextContent('Not today')

    documentsAre([])
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('No documents yet')).toBeVisible()
  })

  it('polls only while something can change', () => {
    const verified = kycDocument({ status: 'VERIFIED' })
    expect(pollInterval([verified, kycDocument({ status: 'PENDING' })])).toBe(2_000)
    expect(pollInterval([verified, kycDocument({ status: 'MANUAL_REVIEW' })])).toBe(15_000)
    expect(pollInterval([verified, kycDocument({ status: 'REJECTED' })])).toBe(false)
    expect(pollInterval(undefined)).toBe(false)
  })
})

describe('upload', () => {
  it('uploads a dropped image and shows it in the list', async () => {
    let uploads = 0
    documentsAre([], [kycDocument()])
    server.use(
      http.post(url('/kyc/upload'), () => {
        uploads++
        return HttpResponse.json({})
      }),
    )
    renderApp('/')
    await screen.findByText('No documents yet')

    fireEvent.drop(screen.getByTestId('dropzone'), { dataTransfer: { files: [image()] } })

    expect(await screen.findByText(/Upload complete/)).toBeVisible()
    expect(await screen.findByText('Processing')).toBeVisible()
    expect(uploads).toBe(1)
  })

  it('refuses unsuitable files before sending them', async () => {
    documentsAre([])
    const user = renderApp('/')
    const input = screen.getByLabelText('ID card image')

    await user.upload(input, image('scan.pdf', 'application/pdf'))
    expect(await screen.findByRole('alert')).toHaveTextContent('Only JPEG and PNG')

    const large = image()
    Object.defineProperty(large, 'size', { value: 10 * 1024 * 1024 + 1 })
    await user.upload(input, large)
    expect(await screen.findByText('The image is larger than 10 MB.')).toBeVisible()

    fireEvent.drop(screen.getByTestId('dropzone'), { dataTransfer: { files: [image(), image()] } })
    expect(await screen.findByText('Please choose one file at a time.')).toBeVisible()
  })

  it("shows the server's reason for refusing an upload", async () => {
    documentsAre([])
    server.use(http.post(url('/kyc/upload'), () => error(415, 'Only JPEG and PNG images are accepted')))
    const user = renderApp('/')
    await user.upload(screen.getByLabelText('ID card image'), image())
    expect(await screen.findByRole('alert')).toHaveTextContent('Only JPEG and PNG images are accepted')
  })
})
