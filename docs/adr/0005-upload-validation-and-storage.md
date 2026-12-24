# ADR 0005: Validate uploads by content and store them under generated names

- Status: Implemented
- Date: 2026-12-24

## Context

The client's filename was part of the stored path and any file was accepted. The filename, the extension and the `Content-Type` header are all controlled by the client.

## Decision

- Accept only JPEG and PNG, recognised by file signature and a readable image header.
- Limit files to 10 MB and 50 megapixels. The pixel limit stops small files that decode to huge images.
- Store files through `StorageService` as `<uuid>.<extension>`, where the extension comes from the detected type. The client's filename is never used or stored.
- `LocalStorageService` is the only implementation.

## Consequences

- Path traversal through the filename is not possible, and names cannot collide.
- PDF is rejected. The worker cannot read it, and rendering PDFs would add a large attack surface.
- The original filename is lost. Nothing needs it today.
- Files are read into memory for validation. With the 10 MB limit this is acceptable; larger files would need streaming.
- The check proves that a file starts as a real image. It is not a malware scan.
