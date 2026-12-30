# RENTPDF v4 — linked rental appendix

V4 is a new closed, platform-independent .rentpdf wire version; it is unrelated
to RENTBACK v4. Readers must preserve V1–V3 and reject unsupported versions.
All V3 canonical JSON, data, evidence, device, ZIP, hash, and decision rules
apply. V4 supports only a linked MOVE_IN or MOVE_OUT inspection.

* manifest.formatVersion = integer 4; documentType = LEASE_APPENDIX.
* document.leaseReference is required, with exactly these fields:
  agreementId (canonical UUID, different from the appendix documentId),
  agreementRevision (integer 1–999999), agreementSha256 (64 lowercase
  hexadecimal characters), kind (MOVE_IN or MOVE_OUT).
* inspection.kind must equal kind, baseline must be null, leaseAgreement is
  forbidden. At least OWNER and TENANT participants are required.
* The reference is part of the canonical signed document, not a local index
  or transport hint. Changing it changes the content hash. Advance/revise
  preserves V4 and the lease reference. Participant editing is not allowed.
* On creation, verify the exact parent archive with the V3 reader; require
  a complete signed lease (not annulled), a completed corresponding local
  inspection, stable property UUID and identical address/owner/tenant.
  Copy the parent property title and participants exactly, including their IDs.
  Do not modify the parent. Evidence and decisions belong to each appendix.
* Before preparing, signing or rejecting, verify the exact fully signed parent
  locally (ID, revision, content hash, property UUID, title, address, owner,
  tenant, and canonical participants must match). A locally known annulled
  copy of that exact lease blocks new decisions. Missing, mismatched or
  incomplete parent: allow importing and reading, but do not sign. Import the
  exact parent and reopen the appendix. A stored signed appendix can still
  be read/exported; do not imply that the parent is present or legally valid.
* The review and generated final PDF display the agreement reference.
* Root agreement and appendix remain separate files. The agreement reference
  identifies content, not a legal status or identity proof. No server means
  there is no global revocation check; an annulment on another device is not
  automatically discovered. A signature image and checksum are not qualified
  cryptographic identity verification.

Android implements this workflow. Future iOS/desktop clients must implement
these same rules, not assume a platform-specific database or local file slot.
Independent fixture v4-linked-handover.rentpdf references v3-lease-signed.rentpdf;
scripts/generate-v4-fixtures.py regenerates it and its canonical payload
vector. scripts/test-interop.py checks structural and parent matching rules.
A signed baseline link for comparisons, multi-file package export, amendments,
and migration of externally supplied leases are separate future steps.
