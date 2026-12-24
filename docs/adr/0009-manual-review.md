# ADR 0009: Manual review as the destination for every unclear case

- Status: Implemented
- Date: 2026-12-24

## Context

Technical failures and doubtful results need an outcome. Rejecting the applicant is wrong, and leaving the document in `PROCESSING` hides the problem.

## Decision

- Low confidence, exhausted retries, permanent processing errors and timeouts all lead to `MANUAL_REVIEW`, with the reason stored on the document.
- Admins list open reviews, view the image and resolve a review as `VERIFIED` or `REJECTED` with a mandatory note. The reviewer, time and note are stored.
- Reviewers cannot decide on their own documents.
- A job runs every minute and moves documents that made no progress for 30 minutes to `MANUAL_REVIEW`. The limit is longer than all retry delays together (about 13 minutes).
- A result that arrives after the timeout is ignored.

## Consequences

- Every document reaches a final state or a person. A lost message cannot leave one stuck.
- During an outage or a backlog of more than 30 minutes, many documents move to manual review although they could still have been processed. The timeout is configurable, and `kyc.documents.open` shows the effect.
- Ignoring late results is simple and predictable, but the reviewer does not see them.
- The first admin must be created with an SQL statement (see the README). An API for it would need its own security design.
