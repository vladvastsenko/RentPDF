# RentPDF cross-platform contract and acceptance plan

**Scope now:** Android is the only application under active development.
Do not start platform-specific iOS, desktop or browser clients yet. The wire
format, independent tests and frozen compatibility requirements are the
foundation for later implementations.

## Platform-neutral contract

- .rentpdf (MIME application/vnd.vladi.rentpdf+zip): self-contained portable
  document, immutable revisions, participant/decision IDs, source evidence,
  optional encryption and complete checksums.
- .rentbackup: password-encrypted logical records and original files (not
  SQLite, local database files or platform credentials).
- .pdf: ordinary final/read-only PDF, independently accessible on all
  platforms, not an editable signing container. An incoming derived PDF is
  not authoritative; generate a new one from the validated content.
- RENTPDF v1-v4 and RENTBACK v1-v4 are existing wire versions. Preserve
  previously issued documents/decisions exactly; never recanonicalize or
  upgrade them in place. Unsupported versions must fail closed with no
  partial restore or signing. Changed signed semantics, unknown fields or new
  required extensions need an explicit supported format version. V4 links a move-in or move-out appendix to an exact signed lease using [the V4 contract](RENTPDF-v4.md).
- Stable UUIDs, UTF-8 scalar strings (no Unicode normalization), ASCII enum
  codes, UTC ISO instants, date-only calendar values, decimal strings, exact
  integer ranges, original photo bytes and SHA-256. Language, timezone,
  layout, billing and device-local data never determine signed identity.
- File names are display hints, not protocol identifiers. Use roles and
  status in human-readable basenames; use short opaque document/participant
  codes to distinguish similar names. Sanitize for Windows/macOS/Linux
  filesystem constraints, preserve Unicode, cap UTF-8 length, and never
  disclose address, participant name or custom role in password-protected
  filenames. Encrypted names may expose generic roles/status and opaque
  identifiers: they do not represent fully anonymous communication.
- Accept .rentpdf via file picker even when a provider assigns ZIP or
  octet-stream instead of custom MIME. Never use name, MIME type or
  filename suffix alone to decide a document is valid.
- Keep original image bytes and exact hashes. Use JPEG/PNG as the
  interoperability baseline for new clients; when a client cannot decode an
  existing image format, it must refuse signing instead of hiding evidence
  or silently converting signed bytes. Signature and linked annotation
  images use PNG. Respect EXIF orientation, and display attachments or
  explicitly prevent signing if required content cannot be reviewed.
- ZIP paths are logical, case-sensitive names. Never map arbitrary archive
  entries directly onto a case-insensitive or Unicode-normalizing local
  filesystem. Validate paths and detect collisions; use private staging,
  bounded reads, CRC/hash checks and atomic commits. Keep original
  content-addressed paths when writing new interoperable packages.

## Signing workflow across platforms

1. Originator creates a document, adds all required parties with stable IDs,
   selects readiness and exports an invitation addressed to a pending party.
2. Recipient imports a copy, validates its format/checksums and sees every
   material term, record, photo, attachment and existing decision before
   confirming. The review must fail closed if image evidence cannot be
   decoded; provide access to attachments and separate acknowledgement.
   Check the reviewed document ID, wire version, revision, content digest,
   addressed participant and existing decision digest again before saving a
   decision. A change requires another review. Opening an external viewer
   does not verify that a person has read an attachment. Import, viewing,
   signing/refusing and return are free.
3. The first decision binds the installation to that participant for this
   document across restarts/revisions. Each installation uses its own
   durable, non-synchronized local binding; derive a document-scoped opaque
   tag using its own namespaced identifier. Never copy device bindings,
   identifiers, biometrics/credentials or purchases through backup.
4. Signatures and refusals refer to the same document UUID, revision, digest
   and wire version. Equal decisions are idempotent; different decisions by
   the same party, duplicate device tags, different revisions or lifecycle
   conflicts are never auto-overwritten. A tag that contradicts a local
   reserved participant is an invalid local-role import. Serialize local
   import/commit transactions and reject stale edits against the exact saved
   copy version (the local archive digest is not a wire field). A staged,
   cancelled conflict must not reserve a role merely because it was previewed.
   Preserve an unsigned invitation's pending recipient in generic exports.
   In an unbound installation, adopt an incoming pending target only when
   the local copy is unaddressed; different targets are explicit conflicts.
   A bound installation retains its local role. Where multiple matching
   siblings exist, a directed reimport may select exactly one addressed
   sibling, but an ambiguous unaddressed return must not replace any of them.
5. The final document is complete only after all parties sign. A derived
   final PDF must render both signed inspection snapshots' labels and material
   observations (including renamed/empty rooms and before/after record names).
   Include original and annotated evidence, label unlinked legacy annotations,
   and list attachments with a clear note that their original files reside in
   the portable package. Use the same frozen dates and UTC decision instants,
   not local time or local presentation profiles, to represent signed data.
   Publish only completed, flushed PDF output; keep previously published PDFs.
   Validate nested portable packages before accepting a backup; no local
   device binding may be recreated merely by validating a backup. Corrections
   produce a new revision without deleting old signatures. A standard PDF
   can be exported independently of interface language.

This enforces one role per installation in normal offline usage. It is not
proof that two physical people/devices are distinct, and not a verified
identity or qualified electronic signature service. A routing hint and file
name are not authorization tokens. Reset installations, modified clients and
hand-edited archives are outside the trust model.

## Future clients and delivery modes (not implemented)

| Platform | Planned boundary |
| --- | --- |
| Android | Native current editor and free signing/return workflow |
| iOS/iPadOS | Native client using the same ZIP, review and decision contract; file type/Files/share registration and native PDF rendering |
| Windows/macOS/Linux | Optional client for opening, reviewing and signing the same packages; no Android runtime or database dependency |
| Browser | Optional recipient workflow for users without an installed app; no requirement for the offline variant |

Both delivery modes are planned:
- **Offline:** send the immutable package through any ordinary file-transfer
  mechanism (mail, messaging, shared folder, etc.); password can be sent by
  a separate channel. No RentPDF server, account or mandatory upload.
- **Optional online:** later design an explicit, consent-based invitation
  and return service using the same versioned content/decision identity.
  Decide authentication, recipient authorization, expiration, encryption,
  retention/deletion, hosting/data residency, and abuse controls before
  implementing it. Do not treat a public shared PDF or unguessable file
  name as signer authentication. Do not add a cloud service now.

The full editor, local backup and platform billing are separate from signers'
ability to review, sign and return an existing document. Do not package one
platform's purchase credentials in documents or create a format tied to a
vendor's cloud service.

## Required acceptance matrix before advertising interoperability

- Android → another Android; later Android ↔ iPhone/iPad and each supported
  desktop/browser client in both directions: invitation, rejection,
  partial signed return, parallel merge, final signature, encrypted package.
- Stable participant role, same-device conflict, incompatible revisions,
  duplicate imports, canceled operations and preservation of old copies.
- Lease and move-in/out inspection; Unicode, line breaks, date-only fields,
  record photos, annotations, attachments and bilingual PDF.
- Unknown material fields or scalar types even with recomputed hashes;
  unsupported versions, unsafe paths, duplicate entries, wrong password,
  oversized/truncated/corrupted files; existing data unchanged.
- Encrypted backup: independent multi-frame v4 vector, no transferred
  device reservation, correct property/template IDs, repeated restore,
  wrong password, missing authenticated end and trailing bytes.
- Physical-device tests for each direction before claiming compatibility.

## Developer checks

    python -m pip install cryptography==50.0.0
    python scripts/test-interop.py
    python scripts/check-locales.py

The Python checks are independent of Android and execute in CI on Windows,
macOS and Linux. They check wire structure and bytes, not complete image
decoding, semantic rendering or signature UI. Android instrumentation covers
its production parser and independent fixture import. Synthetic fixture data
is fictional. There are no real leases, signatures or accounts in the tests.

### Incoming file delivery on each OS

An OS open/share event is not the same as a successful import. Android
queues up to 32 temporary content URI references; a future client should
likewise queue or explicitly reject excess arrivals, retain the queue
through ordinary screen recreation, and require explicit confirmation to
replace an open document. Remove only the exact reference just processed
or dismissed. Validate untrusted input using the portable container
contract, never trust the file name or MIME type as proof of authenticity.
If the operating system revokes access, request the original again.

### Store entitlement

Use a platform-specific store adapter to produce the common feature
entitlement; never put billing receipts, device cache, trial state or
store offer tokens in RENTPDF/RENTBACK. Android implements a Google Play
adapter in 0.7.6; see [Premium setup](PREMIUM.md). Future StoreKit or
desktop implementations are not part of this change. Free review,
signing, file return and final signed PDF export must not require store
connectivity, a purchase, or a shared account.
