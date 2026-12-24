import { QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { App } from '../App'
import { session } from '../auth/session'
import { createQueryClient } from '../queryClient'
import { TOKEN } from './server'

/** Renders the whole application at a path, signed in unless told otherwise. */
export function renderApp(path: string, { signedIn = true } = {}) {
  if (signedIn) session.start(TOKEN)
  render(
    <QueryClientProvider client={createQueryClient()}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  // The file input's accept filter is off, because dropped files bypass it as well.
  return userEvent.setup({ applyAccept: false })
}
