# RENTBACK1 — logical payload version 4 (inspection templates)

Version 4 extends v2/v3 without changing the authenticated envelope, manifest
hashing, or binary asset paths. It is emitted when a saved template or a
template-derived inspection exists; exports without template data continue
using v2/v3. The v4 payload may include the same optional presentation object as
v3. Readers of earlier versions must reject v4 rather than silently drop data.

- Add table inspection_templates with string fields id (canonical UUID),
  name (nonempty, up to 120 UTF-16 code units, trimmed), layout (UTF-8
  JSON array encoded as a string in the logical row).
- Each layout room has id (UUID), kind (RoomKind code), name (optional custom
  label), elements (array). Each element has id (UUID), kind (ElementKind
  code), name (optional custom label). Stable identifiers are unique within
  their respective room/list. Max 100 rooms, 100 elements per room, 1000 total;
  each saved room must contain at least one element. Labels are trimmed, max
  120 UTF-16 code units, without control characters.
- Add nullable layoutTemplateId to inspections. A non-null UUID identifies the
  source template, which may have since been deleted. This is local provenance,
  not a foreign key or a field of the signed .rentpdf content.
- When reading v1–v3, add an empty inspection_templates array and null marker
  to every inspection. v1 also applies the existing v2 record migration.
- Restore validates the layout and merges without overwriting existing rows.
  Portable signed documents continue to carry only their frozen inspection
  structure, not the reusable template catalog.


## Independent multi-frame transport fixture

docs/fixtures/rentback-v4-vector.json contains a public synthetic encrypted
backup encoded in Base64, its fixture password, SHA-256 of exact decrypted
ZIP bytes, and the expected property/template UUIDs. It includes a real v4
logical payload with one property and one reusable layout (no personal data),
two authenticated nonempty frames and the mandatory authenticated final
empty frame. Regenerate using python scripts/generate-backup-vector.py.
The fixed salt and nonce are for this vector only. The Android restore test
and independent Python tests verify it without exporting an Android database.


## Verified Android delivery (0.7.10)

This does not change the transport or payload. Android creates an encrypted
cache file before opening a file picker, refuses nonempty destination files,
then compares the saved file's byte count and SHA-256 with the encrypted
source. A provider must support read-back to report a verified save. A
failed picker save can leave an empty or partial new file; it is not reported
as successful and existing files are not intentionally overwritten. Shared
copies are complete before handing off to another application, but its final
destination is not verified by RentPDF. Other platforms should implement
equivalent staged publication and verification using native file APIs.
