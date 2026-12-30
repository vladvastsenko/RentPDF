# RENTPDF v3 — separate-device signing and rental agreements

This specification extends [v1](RENTPDF-v1.md) and [v2](RENTPDF-v2.md).
It applies equally to Android, iOS and any future desktop implementation.
No platform database, Android URI, cryptographic keystore file or Swift-specific
archive is part of the interchange. ZIP paths, UTF-8 canonical JSON, UUIDs,
ISO 8601, SHA-256, bounds, asset validation and the optional v1 password
envelope are unchanged. Clients must reject unsupported format versions.

## Changes to manifest and signed payload

* `manifest.formatVersion`: integer 3.
* `document.signingPolicy`: string `ONE_DEVICE_PER_PARTICIPANT`, required
  and included in canonical signed content.
* `manifest.documentType`: `INSPECTION` or `LEASE`, derived from the
  presence of `document.leaseAgreement`. Reject inconsistent values.
* Optional `manifest.recipientId`: UUID of a participant in a ready
  document. This is a delivery hint; it is not part of the signed content.
  A recipient client only offers signing/rejection to that participant.
  A recipient may forward a copy addressed to a different pending
  participant, without modifying signed content. A generic copy has no
  recipientId. Import into an existing exact revision preserves the local
  routing hint; it does not switch the local signing role.
* Every v3 decision (SIGN or REJECT) has `deviceTag`: exactly 64 lowercase
  hexadecimal SHA-256 characters. The tag is an opaque document-scoped
  installation/device pseudonym; it is not a raw identifier, an identity
  certificate, or attestation. Tags are unique across all decisions within
  one document revision. A merge of two compatible copies must first
  reject a union containing duplicate tags or conflicting participant
  decisions; no valid signatures are overwritten.

The canonical content hash is unchanged: SHA-256 over canonical UTF-8 JSON
with exactly `documentId`, `revision`, `document`, and `participants`.
Adding a decision, changing the routing hint, or generating a PDF does not
change it. Decision records and files are checked through checksums.json and
the existing revision/content linkage. The deviceTag is in the decision
record, not the signed content.

A supported client must reserve the first selected participant UUID locally
for the document ID, outside transferred containers and portable backups.
Retain the reservation across local revisions and restarts. A decision on
the same device for another participant is refused, even after importing
another unsigned copy. The same participant can sign a new revision again.
A client must also refuse a second decision in the revision when the local
tag already appears in that revision, and recover the local reservation
when importing its own decision.

The Android v3 client derives the tag as SHA-256 of UTF-8
`RentPDF-device-v1\0<document UUID>\0android:<ANDROID_ID>`
(where \0 represents an actual null byte). The identifier is scoped by
Android to application signing key/user/device, not a physical-device
attestation. The local reservation is stored atomically in the no-backup
directory. Future iOS/desktop clients should use their own platform-specific
stable local identifier (namespace e.g. ios: or desktop:) with the same
document-scoped hashing recipe. All readers treat the tag as opaque;
they do not need, receive or compare the raw platform identifier.
Use durable non-synchronized local storage for reservations.

Offline limitations: ordinary supported use enforces one participant per
device per document. Reinstallation/data erasure, device reset, separate
OS profiles, modified clients and hand-edited containers can evade some
client-side restrictions. The file format can detect repeated tags, not
prove physical separation, identity, authorship, qualified signatures or
legal validity. Never present these checks as attestation.

## Lease agreement

A lease is a v3 document using the same stable property identity fields in
`inspection` with empty rooms and records, no baseline, and no
annotations. Its own signed content is `document.leaseAgreement`, an
object with **exactly** the following string keys:

| Key | Meaning |
| --- | --- |
| propertyType | User-entered real estate type |
| area | User-entered area |
| ownerContact | Landlord contact details |
| tenantContact | Tenant contact details |
| start | ISO 8601 date-only YYYY-MM-DD or empty draft |
| end | ISO 8601 date-only YYYY-MM-DD or empty (unspecified) |
| rent | Monthly rent, non-negative decimal string or empty draft |
| currency | Three uppercase ASCII letters, e.g. EUR |
| deposit | Non-negative decimal string or empty |
| payment | User-authored payment terms |
| utilities | User-authored utilities and other charges |
| termination | User-authored termination/notice terms |
| terms | Other user-authored terms |

Amounts use ASCII decimal point, 1–16 integer digits and 0–8 fractional
digits; no floating-point JSON scalars. A nonempty end cannot precede
a nonempty start. First four fields max 1000 UTF-16 code units; each free
text term max 20,000. Ready leases require a property address, start, rent
and at least one OWNER (landlord) and one TENANT. Participants contain
the names and roles of all signers. Attachments are supported and remain
in signed content. Editing terms advances the revision; once ready, terms
are immutable. User-written terms are preserved verbatim in PDF export;
only labels are localized. There are no automatically generated country-
specific legal clauses. Users supply their own conditions and check the
applicable requirements. Creation/editing is Premium; signing, viewing,
importing and returning an existing agreement are free.

## Compatibility and fixtures

Recognize original v1/v2 finished documents and decisions without rewriting
them. New signatures require v3; an older active or ready document needs
a new revision, which removes earlier decisions **from the new revision
only**. Preserve the old copy unchanged. All new documents use v3. New
readers support all three versions; old readers must reject v3.

The independently generated fixtures under `docs/fixtures` are:
- v3-tenant-invitation.rentpdf: unsigned ready copy targeted at TENANT.
- v3-owner-signed.rentpdf and v3-tenant-signed.rentpdf: compatible parallel
  copies with different tags; the union has two decisions.
- v3-same-device-conflict.rentpdf: individually valid copy whose tag equals
  the owner's in the parallel copy; merging those copies must fail.
- v3-canonical-payload.json and .sha256: canonical-byte/hash test vector, including a C0 control character.
- v3-lease-signed.rentpdf and v3-lease-canonical-payload.json / .sha256: fully signed lease and its independent canonical hash vector.

Regenerate with `python3 scripts/generate-v3-fixtures.py`. Fixture data is
synthetic, including device tags and signature images. Real Android-to-iOS
interchange needs a future Swift implementation and physical-device tests.


## Closed v3 schema and subsequent versions

v3 readers must validate the supported object shape and exact scalar types
before presenting content for signature. The supported fields are those emitted
by the reference encoders (see Snapshot, LeaseTerms, PortableSchema and
fixtures). Unknown fields in a v3 manifest, document, participant, decision,
inspection, room, item, record, asset, mark or history object are rejected,
even if all checksums are recalculated. The version-1/2 legacy reader keeps
historical behavior; old files are not retroactively rewritten. A legacy
document containing an extension unsupported in v3 must be explicitly
reviewed and recreated in a supported version, never silently dropped or
signed as though the new field had been understood.

To keep the wire contract implementable independently, the exact known fields
are listed below. All values are strings unless stated otherwise. Brackets
indicate optional fields, not part of the name. Nullability is explicit.

- Manifest: documentId, contentSha256, createdAt, title, lifecycle,
  documentType, formatVersion (integer), revision (integer), ready/sent
  (boolean), [recipientId].
- Document: signingPolicy, inspection (object), baseline (object/null),
  attachments/annotations/history (arrays), [leaseAgreement] (object).
- Inspection: id, propertyId, kind, propertyName, address, owner, tenant,
  createdAt, rooms/records (arrays), [observedDate].
- Room: id, sourceId, kind, name, items (array).
- Item: id, logicalId, kind, name, condition, comment, damageSize, repairCost,
  repairDue, repairStatus, needsRepair (boolean), photos (array).
- Record: id, logicalId, category, label, identifier, issued, returned,
  reading, unit, quantity, condition, note, [recordDate], [inventory]
  (object per v2), [photos] (array).
- Photo: id, path, sha256, addedAt, [captureMetadata] (string/null).
- Attachment: path, sha256, [id], [name], [mimeType].
- Unlinked annotation: path, sha256. Linked annotation: path, sha256,
  photoId, sourceSha256, marks (array). Each mark: kind, color, text,
  points (array of integer pairs).
- History: id, at, action, parentSha256 (string/null), [targetId] (string/null).
- Participants root: participants (array); each id, name, role, customRole.
- Decisions root: decisions (array); each id, participantId, documentId,
  contentSha256, decision, at, reason, deviceTag, revision (integer),
  acknowledged (boolean), path/sha256 (string/null).
- Lease: the thirteen exact string keys in the table above.

A merge also requires the same formatVersion. The Android importer recovers
its local participant reservation from an imported own-tag decision only if
consistent with any existing reservation; a mismatching participant is
rejected. Filename codes are a usability aid only; canonical document and
participant UUIDs are authoritative.


## Verified Android file delivery and lease review (0.7.11)

The v3 wire format is unchanged. Android keeps a lease editor scoped to
the saved document and content hash; invalid intermediate fields and
unsaved text may survive activity recreation, but stale edits are not
applied to a different revision. The editor displays the frozen named
parties separately from the participant/signature list. It does not update
the property's master record.

A system file-picker save writes an already-generated .rentpdf copy to
a new empty destination, then verifies the saved byte count and SHA-256.
The local shared status is updated only after verified save or a successful
share-chooser handoff; neither status proves that a recipient received or
read the document. These rules can be implemented with each platform's
native file APIs, without changing signatures or portable fields.
