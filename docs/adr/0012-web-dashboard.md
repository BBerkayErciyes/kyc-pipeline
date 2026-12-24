# ADR 0012: React dashboard behind a same-origin proxy

- Status: Implemented
- Date: 2026-12-24

## Context

Applicants need to upload documents and follow their status, and reviewers need to see the image next to the extracted data. Until now this was only possible with an HTTP client.

## Decision

- React and TypeScript, built with Vite. TanStack Query handles loading, errors, retries and polling. There is no component library and no global state library.
- **Polling instead of push.** The document list is requested every 2 seconds while a document is being processed, every 15 seconds while one waits for a reviewer, and not at all once everything is final. It pauses while the tab is in the background.
- **Same origin.** nginx serves the files and forwards `/api` to the backend. In development, Vite does the same. The backend needs no CORS rules.
- **The token is kept in `sessionStorage`** and sent in the `Authorization` header. Images are fetched with that header too and shown through an object URL, because an `img` tag cannot send it.
- `GET /api/v1/auth/me` tells the client the user's role. The client uses it only to hide pages. The server checks the role on every request.
- The API answers 401 if nobody is signed in and 403 if the user lacks the role, so the client can tell an ended session from a missing right.

## Consequences

- Polling costs requests, but it needs no open connections, works through any proxy and fits a process that takes seconds. Server-sent events would be the next step with many users.
- A script injected into the page could read the token. An `HttpOnly` cookie would prevent that, but needs CSRF protection and changes to the backend's login. The risk is reduced by a strict Content Security Policy, React's escaping and the separate storage per tab.
- A token stays valid for 24 hours after signing out, because the backend cannot revoke tokens.
- After a user becomes an admin, the page must be reloaded once.
