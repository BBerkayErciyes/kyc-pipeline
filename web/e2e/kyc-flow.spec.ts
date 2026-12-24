import { randomUUID } from 'node:crypto'
import { expect, type Page, test } from '@playwright/test'
import { makeAdmin } from './admin'
import { drawSpecimen } from './specimen'

const PASSWORD = randomUUID()
// OCR runs on the CPU and may need a while on a small machine.
const OCR = { timeout: 90_000 }

async function register(page: Page, email: string) {
  await page.goto('/register')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Create account' }).click()
  await expect(page.getByRole('heading', { name: 'My documents' })).toBeVisible()
}

async function upload(page: Page, readable: boolean) {
  const buffer = await drawSpecimen(page, { readable })
  await page.getByLabel('ID card image').setInputFiles({ name: 'specimen.png', mimeType: 'image/png', buffer })
  await expect(page.getByText('Upload complete.')).toBeVisible()
}

test('a clear document is verified, an unclear one is approved by a reviewer', async ({ page, browser }) => {
  const run = randomUUID().slice(0, 8)
  await register(page, `applicant-${run}@example.com`)
  const documents = page.getByRole('list', { name: 'Uploaded documents' }).locator(':scope > li')

  await upload(page, true)
  await expect(documents.first().getByText('Verified', { exact: true })).toBeVisible(OCR)

  await upload(page, false)
  await expect(documents).toHaveCount(2)
  const unclear = documents.first()
  await expect(unclear.getByText('In review', { exact: true })).toBeVisible(OCR)
  await expect(unclear.getByText('The text could not be read clearly.')).toBeVisible()
  const shortId = (await unclear.getByRole('heading').innerText()).replace('ID card ', '')

  // A separate context has its own session, like another person's browser.
  const adminPage = await (await browser.newContext()).newPage()
  const adminEmail = `reviewer-${run}@example.com`
  await register(adminPage, adminEmail)
  await expect(adminPage.getByText(adminEmail)).toBeVisible()
  await expect(adminPage.getByRole('link', { name: 'Review queue' })).toBeHidden()
  makeAdmin(adminEmail)
  await adminPage.reload()

  await adminPage.getByRole('link', { name: 'Review queue' }).click()
  await adminPage.getByRole('link', { name: shortId }).click()
  const image = adminPage.getByRole('img', { name: 'Uploaded ID card' })
  await expect(image).toBeVisible()
  expect(await image.evaluate((element: HTMLImageElement) => element.naturalWidth)).toBe(1000)
  await adminPage.getByLabel('Note').fill('Compared with the original (synthetic).')
  await adminPage.getByRole('button', { name: 'Approve' }).click()
  await expect(adminPage.getByText(`Document ${shortId} was approved.`)).toBeVisible()

  // The applicant's page notices the decision by itself.
  await expect(unclear.getByText('Verified', { exact: true })).toBeVisible({ timeout: 30_000 })
})
