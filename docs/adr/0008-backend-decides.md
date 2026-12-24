# ADR 0008: The worker extracts, the backend decides

- Status: Implemented
- Date: 2026-12-24

## Context

The worker set the document status itself: any 11-digit number meant `VERIFIED`, everything else `REJECTED`. A blurry photo of a valid card was rejected, and business rules lived in the OCR code.

## Decision

The worker reports fields and a confidence value. `DecisionService` in the backend applies these rules in order:

| Condition | Outcome | Reason |
| --- | --- | --- |
| Mean OCR confidence below 0.80 | `MANUAL_REVIEW` | `LOW_CONFIDENCE` |
| No 11-digit number | `REJECTED` | `NO_DOCUMENT_NUMBER` |
| Expiry date in the past | `REJECTED` | `DOCUMENT_EXPIRED` |
| Wrong checksum | `MANUAL_REVIEW` | `INVALID_CHECKSUM` |
| No expiry date found | `MANUAL_REVIEW` | `EXPIRY_DATE_NOT_FOUND` |
| Otherwise | `VERIFIED` | |

The threshold is configuration (`app.decision.min-confidence`).

## Consequences

- Rules can change without touching the worker, and they are tested without OCR.
- A document is only rejected automatically if the text was readable. Doubt costs reviewer time instead of a wrong rejection.
- The threshold of 0.80 was chosen by judgement and checked with a handful of synthetic images. It needs tuning with representative data.
- The mean confidence can hide one badly read field. The checksum covers this for the ID number, but not for dates.
