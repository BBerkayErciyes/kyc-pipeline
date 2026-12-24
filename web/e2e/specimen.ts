import type { Page } from '@playwright/test'

/**
 * Draws a synthetic ID card in the browser, so no document image is stored in the repository.
 * The number is a widely used dummy that satisfies the checksum.
 */
export async function drawSpecimen(page: Page, { readable }: { readable: boolean }): Promise<Buffer> {
  const dataUrl = await page.evaluate((readable) => {
    const canvas = document.createElement('canvas')
    canvas.width = 1000
    canvas.height = 630
    const context = canvas.getContext('2d')!
    context.fillStyle = '#e3ecf3'
    context.fillRect(0, 0, 1000, 630)
    context.fillStyle = '#a32a2a'
    context.font = 'bold 40px Arial, sans-serif'
    context.fillText('SPECIMEN - NOT A REAL ID', 50, 75)
    context.fillStyle = '#101010'
    context.font = '36px Arial, sans-serif'
    const lines = ['Identity No', '10000000146', 'Surname: SPECIMEN', 'Date of Birth', '31.01.1990', 'Valid Until', '31.01.2035']
    lines.forEach((line, index) => context.fillText(line, 50, 150 + index * 70))
    if (!readable) {
      // Shrinking and enlarging again gives a badly blurred photo.
      const small = document.createElement('canvas')
      small.width = 200
      small.height = 126
      small.getContext('2d')!.drawImage(canvas, 0, 0, 200, 126)
      context.drawImage(small, 0, 0, 1000, 630)
    }
    return canvas.toDataURL('image/png')
  }, readable)
  return Buffer.from(dataUrl.split(',')[1]!, 'base64')
}
