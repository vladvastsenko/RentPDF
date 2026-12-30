# RentPDF — Property Inspection & Handover
Native Android app by VLADI Mobile Tools & Vision — https://vladi.fi/rentpdf (planned)

## 0.5.0 development prototype
Kotlin, Jetpack Compose, Room, DataStore; Android API 26–36. No server, registration, analytics, ads or internet permission. Debug package `fi.vladi.rentpdf.dev`; public release build deliberately blocked until production requirements are implemented.

Implemented: native PDF export and preview (A4/A3, bilingual labels, comparison photo pairs, local sharing), SHA-256 integrity and available EXIF capture dates, report revisions, handwritten signatures, key/meter/inventory records, multiple properties, configurable room lists, direct start of an inspection even without preconfigured rooms (rooms added in a draft are stored as a property template), inspection snapshots, six inspection types, nine condition statuses, notes and repair metadata, localized calendar date selection for leases, repair deadlines, actual inspection dates and handover records, camera/gallery imports with separately stored originals and optimized previews, pinch zoom and non-destructive photo markup (arrows, ellipses, rectangles, freehand and text), locked completed reports, linked move-out checks with fresh ratings, comparison by stable room/item IDs. All 25 VLADI locales have complete string catalogs for the implemented interface and PDF labels, with independent PDF language selection (Norwegian uses nb). Translations require native-speaker review. Calendar, document import and encrypted local backups are implemented. Optional Android screen-lock protection and encrypted backup sharing to available cloud providers are implemented. Direct Drive API sync, Play Console setup, live purchase/restore QA, UMP and full physical-device QA are pending. All core features work offline in free mode; standard debug builds unlock developer Premium. No real ads or payments have been activated.

## 0.4.7 PDF presentation

New PDF layout preferences in Settings include preparer, contact details, header, footer, private PNG logo (first or all pages), page size and photo density. Per-report presentation overrides do not change the default settings or the inspection. Report types include full handover, condition, inventory, keys, damage and custom title/notes with full inspection content; the latter is not a blank free-form editor. Extracts label existing signatures as belonging to the source inspection. Comparative PDFs render aligned, paginated before/after columns and retain all source observations. Numbered photo appendix groups photos across elements, with wrapped captions, room/item references and numbered photo references in the body (technical photo metadata is stored internally, not printed). The 9-photo comparison option uses 8 cells to maintain pairs. Every page includes a page number; missing evidence photos cause explicit export failure. Full-screen native PDF preview supports pinch/pan, double tap, zoom controls and bounded bitmap decoding. No Room schema changes. Signed exchange exports remain full, use the frozen baseline only and exclude local profile/custom text. At version 0.4.7 profile preferences/logo were local only; version 0.4.9 adds them to encrypted backups. Synthetic sample PDF is produced by instrumented QA and uploaded to CI for visual inspection.

## 0.4.6 Condition comparison

The home comparison screen now allows choosing any two distinct inspections of the same property, including independent checks and clearly labelled drafts. It guides users when fewer than two inspections exist, defaults to a linked move-in or the closest earlier observation, and allows reversing the direction. Each inspection remains unchanged. On-screen results are free, with status counts, filtering, comparison of notes and repair data, side-by-side photos and key/meter/inventory records. Matching prefers preserved identities, then exact unique type/name keys (meter number for independent meters); ambiguous duplicates remain separate. Advanced comparative PDF output uses the explicitly selected pair, with both dates, revisions, draft status and the matching explanation. Signed portable documents still use only their frozen baseline. No database migration or destructive update is required.

## 0.4.5 Calendar, documents and local backup

Calendar month grid combines lease dates, inspection dates, key handover dates and repair deadlines with editable user events; local opt-in inexact daily reminders around 09:00 (Android notification permission and battery restrictions apply). Imported documents are private copies up to 100 MiB, optionally linked to a property; PDF preview is native, other files use a system viewer/share chooser. New generated PDFs have a property metadata sidecar; unlinked older PDFs remain in the global archive.

Password-encrypted local backups use the portable [RENTBACK1 format](docs/RENTBACK-v1.md), including inspection rows, photos, signatures, exchange files, reports, events and imported documents. No internal Room database files or preferences/purchase credentials are exported. Restore is available even without Premium and merges exact matches without replacing existing data; any conflict cancels the transaction. Export requires Premium. SAF allows choosing a local file provider, including a cloud provider if installed; dedicated Google Drive integration is not implemented. Secrets cannot be recovered. Limits: 2 GiB archive, 512 MiB per archive entry, 100 MiB imported documents.

## 0.4.4 planned monetization and access

Free: one active property at a time (archive without deleting history, reactivate when the slot is free), unlimited checks and photos, offline basic PDFs, on-screen comparisons and signing. Personal (€4.99 one-time) is a grant for one specific property, adding extended comparative and bilingual PDF generation. Premium (€2.99/month or €24.99/year, planned 7-day trial) permits unlimited properties and all extended features. Custom templates and Google Drive are planned; encrypted local backup export is implemented for Premium, restore for all. Free signed-file import, signing, sharing and complete final PDF generation are never gated; optional bilingual output follows the plan. Historic PDFs, existing drafts, corrections and evidence are retained on downgrade. The active Free slot is stored separately from app settings, not as a purchase entitlement; legacy installs select one property deterministically. Repository checks restrict new properties and new checks, not completion of existing drafts.

The native plans screen is available from the top bar. All 25 locales include feature and purchase-status labels. Since 0.7.6, the Android Play Billing adapter is integrated; checkout is disabled unless a valid Play public license key is configured and the development override is off. Actual eligible offer prices and trial terms come from Play. Personal remains a planned tier with no checkout. Production release remains deliberately blocked; see [Premium setup and QA](docs/PREMIUM.md).

## 0.4.3 usability and PDF names

Tap anywhere on a room element card, including its condition, to open the existing full editor. Completed checks remain read-only. PDF names use `RentPDF_<property address>_<inspection date>.pdf` (property name / creation date as fallback). Independent private directories preserve previous PDFs with identical display names; old report files are still listed. Exported PDFs omit technical photo/attachment checksum strings and algorithm names. The final signed PDF retains the document checksum under its localized label, while the portable container retains all byte-level integrity checks.

## Build
GitHub Actions uses JDK 17, Gradle 8.13 and SDK 36. Run locally with `./gradlew :app:testDebugUnitTest :app:assembleDebug` after installing the same tooling. CI also runs lint, compiles instrumentation tests, verifies APK signature and uploads debug APK. Instrumentation tests must be executed on a device/emulator separately. Trusted main-branch CI APKs use a permanent development key; pull request APKs have temporary signing. Older temporary-key builds may still require data transfer.

## Design baseline
Read-only reference repositories: Tarkastus Site (CI, Room, FileProvider capture, bounded image decoding), MyNest (Compose/Room/DataStore versions, separate debug/production approach), Tarkastus Cloud (PDF file naming and preview workflow), Tarkastus Pro (atomic PDF write). No changes made to these repositories.

## Data guarantees
Stable UUIDs independent of display language. Each inspection snapshots the property identity fields and room/element structure. Mutations of completed inspection items are rejected in the repository transaction. Linked move-out starts unchecked, without copying observations or photos. Comparison reports recorded differences only; no legal conclusions or automated attribution. No destructive migration fallback. The exported Room v1 schema is retained and migrations to v2, v3, v4 and v5 are non-destructive; v3 adds optional annotation metadata and v4 adds date-only fields; v5 adds calendar events and imported document metadata. Android automatic backup and device transfer are excluded; controlled encrypted backups are implemented. App bundles retain all packaged language resources.

## Rename and previous test data
The GitHub repository is now `vladvastsenko/RentPDF` (renamed in place). New production Android application ID and future iOS bundle ID: `fi.vladi.rentpdf`; debug package `fi.vladi.rentpdf.dev`. The legacy database filename `rentcheck.db` is intentionally retained for compatibility. Existing test installs are separate apps. Keep the old app installed. Before opening the new debug app, connect ADB and run `python3 scripts/transfer-legacy.py` from this repository. It saves a private unencrypted tar archive and copies the old private database/settings/photo files into the new debug sandbox only if empty. Keep the archive secure. Do not remove the old app until you have checked data in the new one. The script requires both debug packages installed and an authorized ADB connection; it does not bypass Android app sandboxing. If the new app already has data, use backup-only and do not overwrite it.

## Portable multi-party signing
Independent ZIP snapshots, system share/import, participant roles, transparent PNG signing and acknowledgment, revision freeze, parallel decision union, conflict preservation, rejection, archive/annul, optional password-protected AES-GCM envelope, and final signed PDF are implemented in the exchange module. New signing is available from the inspection screen; received files are opened from Signing and file exchange, without subscription. See [RENT﻿PDF v1](docs/RENTPDF-v1.md) and [fixture files](docs/fixtures). This is not a qualified electronic signature or identity-verification service. Swift implementation and physical cross-device tests are pending.

### Debug build updates with different signing certificates
Older CI builds and untrusted pull request builds use temporary Android debug certificates. Trusted main-branch CI APKs now use a dedicated development key. An existing `fi.vladi.rentpdf.dev` installed from a differently signed APK cannot be updated in place. Do not uninstall it without a verified backup. With authorized ADB, run `python3 scripts/debug-data.py backup rentpdf-data.tar`, then `python3 scripts/debug-data.py verify rentpdf-data.tar`. Only after validation and obtaining the new APK, you may manually replace the old debug install, **do not open the new app yet**, then run `python3 scripts/debug-data.py restore rentpdf-data.tar` and check all data. The helper never uninstalls anything or overwrites an existing database; the private archive is unencrypted, includes database and files, and must be kept secure. This transfer has not been exercised on the user's actual device. A dedicated development signing key is recommended for future test updates.

### 0.4.8 — inventory and handover
Expanded inventory editor (category, manufacturer, model, serial, code, estimated value / currency); record photos for inventory, meters and keys share the existing private photo store with SHA-256 and capture metadata. All additions work offline. Barcode/QR uses the MyNest ZXing pixel decoding approach; local OCR uses the MyNest Tesseract architecture with pinned English, Finnish, Russian, German and French models. OCR results are reviewed before saving; only empty clearly labelled model/serial fields are suggested. No automatic external lookup. User-added OCR text is copied to the comment only on confirmation.
Room schema 6 adds columns and a record photo table with a composite foreign key. Migration does not discard old inspections. Portable and backup format extensions documented in docs/RENTPDF-v2.md and docs/RENTBACK-v2.md; v1 imports preserved. Record photos appear in local, comparison and signed PDFs. Editing of existing records and addition of record photos in shared drafts advance their revision; room/photo annotations are unchanged. Record photos have view, integrity check and removal, not markup tools yet.

### 0.4.9 — protection and portable backup preferences
Optional access protection in Settings for every plan uses Android device
credentials (PIN, pattern or password) and strong biometrics, following MyNest.
Enabling and disabling require system authentication. Locks on startup, screen
off and after a minute in the background. Private content is not mounted before
the first unlock; a modal preserves working drafts during relock. Secure window
prevents screenshots/recents previews when protection is enabled. This is a UI
access gate, not separate database encryption; no PIN/biometric verifier is saved
by the application. Device credential recovery is handled by Android.

Premium encrypted backup export includes presentation preferences and referenced
PDF logo (logical payload [v3](docs/RENTBACK-v3.md), reads v1/v2). Restore is
available on all plans; optional display/PDF settings require explicit confirmation.
Android's file picker permits local or available cloud document providers.
An additional encrypted-file share action supports Google Drive and other
installed share targets; only encrypted bytes are shared, user selects the
destination. No Drive API/OAuth, automatic upload/sync or server. Real Google
Drive account/provider behavior and actual device biometric hardware require
physical device testing. No billing or ads enabled.

### 0.5.0 — reusable inspection templates
Premium users may create, edit, duplicate or delete reusable room/element
layouts, or save the structure of an existing inspection as a new template.
Select the property room list or a saved template when starting an independent
inspection. Applying a template snapshots its stable room and element
identifiers and default unchecked statuses without copying observations, photos,
inventory or signatures. The original property room list is not overwritten.
For move-out linked to a completed template-based move-in, the frozen move-in
layout takes precedence and remains usable without Premium, even after the
template is edited or deleted. New rooms added to a template-derived inspection
remain in that inspection; ordinary property-based inspections retain existing
room-list behavior. Editing a template never changes existing inspections.
Room schema 7 adds the template table and a nullable source marker. Encrypted
backup v4 ([specification](docs/RENTBACK-v4.md)) carries reusable templates and
source markers; old v1–v3 imports remain supported. Signed RENTPDF formats are
unchanged. All payment and advertising providers remain disabled.

## RentPDF visual identity

The original user-supplied PNGs are kept at the repository root. Android packages the identical icon and portrait welcome artwork in drawable-nodpi; the landscape promotional banner is for the website only and is not included in the APK. The application uses teal #086B73, deep ocean #073F46, warm sand #795E35 and paper ivory #F8F5EF, with accessible dark-theme counterparts and unchanged semantic condition colors. The PDF header uses the same teal accent.

## 0.6.0 — complete draft editing and signed PDF options

Inspection drafts can rename, duplicate and delete rooms without changing the property layout or earlier completed reports. Duplicating copies the checklist structure with new identities, not observations or photos. Portable drafts can add, rename, copy and remove rooms, add/remove items, edit all observation and repair fields, add/edit/delete inventory, key and meter records, capture/import/remove photos, and remove attachments. Every operation advances portable revision history; unreferenced assets are removed only from the private draft, while baseline and shared evidence is retained. Ready and signed documents remain frozen; corrections require a new revision. Signed PDF exports offer independent primary/secondary languages (bilingual entitlement), A4/A3 and photo counts; signed content and participant decisions are unchanged. Existing v1/v2 portable formats and Room schema v7 remain compatible. Ads and real payments remain disabled.

## 0.6.1 — property gallery and user-selected backup folders

Property cards link to a dedicated photo gallery. Capture and multi-image import preserve the original bytes, verify decodability, store the detected MIME type and SHA-256, retain capture/addition dates internally and support zoom, sharing and confirmed deletion. Images are property-linked document assets, so they are also accessible in Documents and existing encrypted backups; no Room schema or portable-format migration is required. Property photographs are not automatically inserted into signed inspection snapshots. Inspection photos remain independent.

Premium backup export can retain an explicitly selected Android Storage Access Framework tree URI and use that folder again, without an account or app-managed cloud credentials. The backup is encrypted and completed locally before copying to a new provider document. Providers that do not offer folder access (including some Google Drive installations) still work via the existing Android file picker/share flow. The URI and permission are specific to the device and are never exported in a backup. No automatic synchronization or direct Google Drive OAuth/API integration is enabled. Billing, ads and public release remain disabled by design.


## 0.6.2 — simpler photo presentation

Technical photo dates, SHA-256 strings and per-photo integrity controls are no longer displayed in room inspections, inventory/keys/meters, property galleries or portable document photo views. Gallery cards show the image and relevant actions instead of generated filenames. New PDFs keep numbered photo references, room/item or record names, before/after labels and annotation indicators, without photo capture/addition metadata. Original files, internal dates, hashes, integrity validation and existing signed documents/PDFs are unchanged. Whole-document integrity verification remains available with a clearer localized label.

Device protection now uses the branded welcome as the secure lock overlay. When the activity is resumed, Android authentication opens automatically once per lock. Cancelling leaves a retry button on the same welcome; unavailability still shows a recovery message. After initial authentication the app enters the home screen without a second splash. The original security gate, Android credentials, screen-off/timeout policy and preservation of in-progress drafts are retained.


## 0.7.0 — separate-device signatures and Premium lease constructor

New documents use portable format [RENTPDF v3](docs/RENTPDF-v3.md).
Each device can sign for one participant per document; local role
reservations persist across restarts/revisions. V3 decisions carry opaque,
document-scoped device tags and merges reject duplicate device tags.
Addressed invitation files and signed return copies use the property address,
localized participant role/name, status and revision instead of random
filenames. Signed legacy documents are preserved; to obtain new signatures,
create a v3 revision. A separate Premium lease agreement constructor uses
the selected property, dates, rents, deposit and user-authored terms, and
the shared portable signing/PDF pipeline. Import and signing remain free.
The format and fixtures are platform-neutral for later Swift/iOS or desktop
implementations. Device separation is a client-side offline restriction,
not physical-device attestation. No mandatory registration, ads or live payments.


## 0.7.1 — platform-neutral Android exchange foundation

Android remains the only client under active development. The existing
RENTPDF v1-v3 and RENTBACK v1-v4 formats, application ID and Room schema are
preserved. New v3 imports validate a closed supported field schema and exact
scalar types before presenting content to a signer, so a later client cannot
add undisplayed material terms without a supported new version. Merges
require the same wire version; imports cannot contradict a previously bound
local signing role. Names distinguish the document and participant with
opaque short codes. Password-protected exports avoid address/person/custom
role in the filename while preserving generic role and status.

Independent fixtures and tests verify canonical bytes, archive integrity,
decision conflicts, unknown signed fields, encrypted .rentpdf and the
multi-frame .rentbackup format on Windows, macOS and Linux. Native iOS,
desktop and optional web implementation are deferred. See the
[cross-platform contract and acceptance plan](docs/CROSS-PLATFORM.md).
Physical cross-OS app signing has not yet been tested. No server, production
release, billing, ads, or database migration are introduced.

## 0.7.2 — signing review and device-test coverage

Before drawing a signature, the recipient opens a read-only review of the
document, full inspection snapshots (including both sides of a comparison),
available original/annotated evidence, lease fields, other parties' decisions
and attachments. Evidence images must decode successfully. Attachments are
handed to an Android viewer and the user confirms review; this is not proof
the external file was actually read. The final signature still requires its
own acknowledgement. Immediately before saving a decision, the client
checks the reviewed document ID, version, revision, content digest, decisions
and addressed participant against the validated saved package. A changed
copy must be reviewed again. Legacy missing inspection dates are presented
using the UTC creation date without changing signed bytes.

No wire format or database migration, no new platform client. Device tests
now also run for pull requests on API 26 and 36.

## 0.7.3 — multi-participant return and merge safety

The Android store serializes import/commit operations inside the app process,
compares each edited copy against the exact saved archive version it came
from, and refuses a stale replacement before touching the saved archive.
The screen reloads after a stale save/review. Decisions are never silently
replaced by older copies. Imports staged for a conflict choice cannot claim
a local signing role merely by being opened.

A generic export of an unsigned directed invitation preserves the intended
participant and role-specific filename. The name and bytes are generated
from the same validated snapshot. An unbound installation adopts a directed
invitation when merging into an unaddressed copy; differently addressed
invitations conflict rather than silently switching roles. A bound
installation keeps its local role, and does not adopt another target.
Explicitly retained siblings are selected only by an unambiguous exact
revision/content and directed recipient; an ambiguous return is kept separate
only with user approval. Existing wire versions and the database are unchanged.

New Android integration tests use three isolated stores and simulated
installation bindings to exercise encrypted invitations, parallel and
duplicate returns, refusal, final PDF generation, stale save rejection,
concurrent imports, recipient conflicts and revision preservation.

## 0.7.4 — signed PDF completeness and recovery checks

Fixes a concurrent directory-initialization race identified by the API 26
multi-participant test. Directory creation now tolerates another store
creating the same directory first (and still fails if the directory does
not exist). Android API 36 passed the entire 0.7.3 device suite.

Signed comparative PDFs include both room/item/record labels, complete
room lists including empty rooms, and the original plus annotated evidence
under matching photo references. Historical unlinked annotated images
are rendered on separate pages. A signed snapshot is not described as an
unsigned draft. Completion uses the decision instant in UTC. Attachment
names are listed, explicitly noting original files reside in the .rentpdf
package. The lease summary includes the frozen owner/tenant fields as
well as the signers. Signatures, original photo bytes, document hashes and
wire formats are unchanged.

New PDF output is written to a temporary file and synced before publishing
the final filename; interrupted output is not listed as a report. Encrypted
backup creation and restore independently validate nested .rentpdf packages
without claiming any signing role; corrupt nested content fails before
restore changes existing data. The backup format remains unchanged.
These measures do not guarantee recovery from loss of the device or
physical storage failure; keep an independent encrypted backup.

CI extracts a synthetic signed comparison from Android instrumentation and
checks actual PDF text for both sides, evidence sections, attachment and
signer names. Physical device and future-platform app tests remain pending.

## 0.7.5 — safe incoming document queue

Android accepts content-URI invitations and signed returns through View,
Send and Send Multiple, including share providers using ClipData. Up to
32 distinct pending references are retained across Activity recreation;
invalid or overflowing batches are rejected with an error. Consuming a
reference never removes a different pending document, even during relock.
An arrival while another document is open requires an explicit import or
dismissal; the incoming file cannot automatically replace an active
editor or signature review. Staged conflicts are re-imported after
Activity recreation, without retaining passwords.

These are temporary operating-system URI grants, not an inbox or durable
copy; if the provider revokes access, reopen the original file. Only the
specific RentPDF MIME type is registered; files with generic MIME types
can still be picked manually. The package and backup format are unchanged.


## 0.7.6 — Premium billing boundary

Google Play Billing integration, localized store-driven offers, restore and
subscription management, signed purchase validation, pending/suspended
purchase handling, and device-local encrypted offline proof. The first
online check that no longer returns an active verified subscription
returns the editor to Free without deleting data. Signing and final
signed PDF export remain free. The local offline allowance is up to
seven days from the last successful online client query; exact server
subscription expiry is not available in a signed client receipt.
No trial is fabricated locally and no production payment has been
activated. Prices and trial availability are determined by Play.
The Personal property-bound purchase is deferred. Platform billing
credentials never enter portable documents or backups. The device test
for signed PDF evidence now has an explicit Unit return so JUnit can
execute it. See [PREMIUM.md](docs/PREMIUM.md) for console and QA requirements.


## 0.7.7 — isolated billing QA and encrypted proof tests

An opt-in debug-signed Billing QA variant uses the production package
for Play license testing, but never grants developer Premium. It has a
distinct label and checkout warning; standard .dev remains unchanged.
The build requires a valid public licensing key. CI validates this
variant using a fictional public key and discards the resulting APK.
Adds actual Android SDK Purchase and Keystore cache checks for incorrect
package/product, pending receipt, altered signature, cache tampering,
expiry and clearing. Manual restore clears prior checkout errors before
the ownership check. No Play Console changes, no live payments, and no
document/backup wire change. See [Premium QA](docs/PREMIUM.md).


## 0.7.8 — safe Free/Premium transitions

Keep in-progress template text and explicit inspection selections during
downgrade and restoration. Block new premium saves, prevent late dialog
saves on archived properties, and allow existing valid leases to be
prepared and signed without a subscription. Gate new lease revisions and
material lease changes. Preserve existing inspection history, exported
PDFs, attachments and signatures. Added Compose transition tests and
extended lease signing regression coverage. No changes to portable or
backup schemas, store configuration, or production billing.


## 0.7.9 — user guide and liability information in Settings

Settings now offers all users a localized link to the public manual at
`https://vladi.fi/rentpdf/manual/<language>/` and an offline liability notice.
The notice reproduces the published `#usage-disclaimer` section from the
website's `rentpdf/manual/<language>/index.html` files in
`vladvastsenko/noviproba`, with a direct link to the current online version.
All 25 interface languages are supported; unrecognized languages use English.
Opening web pages is external and requires a browser and connectivity,
but the local disclaimer has no network or Premium requirement.
No account, inspection, or property information is included in these links.
The website's manual still identifies Android 0.6.2; its editorial update
is independent of the app settings changes.


## 0.7.10 — verified backup delivery and migration regression

Complete and validate a private encrypted archive before launching the
system save picker or writing to a selected provider folder. Retain only
the encrypted cache filename while the picker is active (including
activity recreation), not the password. Refuse nonempty destinations,
read back the new file and compare length plus SHA-256 before reporting
success. Providers that do not allow read-back verification cannot report
a verified save; a share target remains outside the application's control.
Expired encrypted staging files are removed from the cache.

Tests simulate silent truncation, changed bytes, appended data, inaccessible
destination and attempted overwrite. The expanded restore regression
transfers real images (including an annotation), a handover inventory photo,
legacy signature data, completed inspection, calendar event and PDFs between
isolated databases, checks file hashes, reopens a PDF, and checks repeated
or conflicting imports. Signed exchange packages retain their original
bytes in the separate nested-package regression. RENTBACK v1-v4 and
RENTPDF v1-v3 are unchanged. Purchase grants, identity bindings, private
security settings and provider permissions remain device-specific.


## 0.7.11 — lease editor and verified signing-file delivery

Keep the selected property snapshot and unsaved (including temporarily
invalid) lease fields through activity recreation or a temporary protection
gate. An existing editor is scoped to the saved slot and content hash; it
cannot apply a stale draft to another revision. Keep terms open after a
failed save. Show the frozen property and named contractual parties while
editing and reviewing the lease, separately from the list of signers.
The property itself is not changed.

Reuse the verified file-delivery routine for saving .rentpdf copies.
A cancelled or failed save does not mark a document as shared; a successful
save requires byte-count and SHA-256 read-back. A successful share chooser
handoff is not proof of receipt. Providers that cannot support read-back
cannot report a verified save.

New instrumentation checks unsaved and invalid form values after saved-state
restoration, Premium transitions, encrypted directed invitations exchanged
by two isolated installations, wrong passwords, one role per installation,
identical signed terms, repeat imports, retained signed revisions and
Premium-only revision creation. The synthetic multi-page lease PDF is
also extracted in CI and checked for all 120 clause markers, named parties,
amounts, contacts and attachment reference. No legal jurisdiction-specific
terms are generated, no schema or billing changes, no actual iOS device test.

## 0.7.12 — adaptive Android editing

- Object and room forms retain their IDs and unsaved metadata through saved-instance-state recreation. The current entitlement still controls saving.
- Settings store only pending field overrides in UI state, including deliberately empty text. Untouched fields continue to follow the current settings repository rather than a stale copy.
- The main screen respects the keyboard inset; the lease editor centers its content on larger displays, stacks form actions on narrower displays or with larger fonts, and includes the actions in the scrollable form when vertical space is restricted. Full-screen PDF previews respect safe system insets.
- Instrumentation adds saved-state recreation and adaptive action layout coverage. No changes to the portable format, cryptography, billing, localization resources or database schema.

## 0.7.13 — media commit and verified PDF export

- Inspection images, record images, property images, imported documents and annotations use a single media transaction gate. After an operation acquires the gate it finishes the staged-file/Room commit or rolls back the new file before a cancelled UI observes the result. A queued operation is still cancellable. Media deletion and completion of an inspection also use the gate.
- Backup export/restore, report generation and the initial creation of a portable inspection coordinate with media mutations. Annotations are synced before their new paths are committed. The existing database and portable file schemas are unchanged.
- PDF Save uses the same non-overwriting byte count and SHA-256 read-back verification used for portable signing files. The original local PDF is kept; a provider that fails verification produces an error. Generated inspection PDF paths and archive selections survive saved-state recreation when the local PDF/document still exists.
- Date selection clears text focus and hides the keyboard; repair fields are separate lazy items so the date button is reachable in a short IME-resized viewport (API 36 regression). Instrumentation adds cancellation-after-commit, blocked snapshot, encrypted backup round-trip, and failed foreign-key rollback coverage with real Room databases and test files. This protects screen recreation, not an absolute guarantee against power loss or a faulty external storage provider.

## 0.7.14 — Android compile correction

The media staging helper now returns Unit to its UI callers, and photo annotation commits explicitly retain the nullable String identifying the old unreferenced annotation. This addresses the 0.7.13 Android Kotlin compiler failure without changing the commit/rollback policy or portable schemas.

The full Android navigation test explicitly dismisses the system keyboard and waits for IME insets before scrolling from the comment field to the repair-date selector. This avoids an asynchronous focus-driven scroll during the API 26 IME resize, while continuing to assert the selected date and the persisted comment in Room. No app binary behavior changes.

## 0.7.15 — offline help, photo tool order and demo ads

- The Settings manual opens locally, in the chosen interface language, on every plan. All 25 languages contain the 11 sections of the published guide at `vladi.fi/rentpdf/manual/` (source: `vladvastsenko/noviproba`, `rentpdf/manual/<language>/index.html`). The 0.6.2 plan/lease section and photo-tool lists are updated for this build; no website resources are required. The site link is optional. The JSON assets are independent of Android UI and can be reused by an eventual iOS implementation.
- Photo annotation order: freehand (initial tool), arrow, circle/oval, rectangle, text. The persisted mark enum and exchange wire format are unchanged.
- Development APK only: Settings → Test ads → enable, then return to Home. A fixed-size Google demo banner is requested only after UMP permits an ad request. Demo IDs only, non-personalized request, no advertising ID permission; no interstitials, no ads on signing/editing/lock/help screens. The toggle is device-local and initially off. Without connectivity, or when the demo app cannot obtain advertising consent, it remains unavailable without blocking the app. No production ad configuration, payments or Play Console changes. Billing QA and release do not include the debug ad SDK or sample manifest configuration. A real release requires a separate production consent and ads review.
- Automated checks: `python3 scripts/check-manual.py`, locale check, existing interoperability fixtures, new UI tests for manual, annotation tool order and test-ads toggle.

## 0.7.16 — approved Free/Premium split and guided lease clauses

- Free work now requires validated internet (not just a Wi-Fi association). On disconnection a modal blocks the working UI without destroying unsaved forms; the local manual and disclaimer always remain readable. The app resumes on reconnection. Verified Premium retains the existing seven-day offline proof grace period. No change to signed receipts or trial logic.
- Free retains one active property, inspections, photos/annotations, condition and damage PDFs, receiving/signing/returning existing exchange files and access to history. Creating handover data, key-only inspections, comparisons/baselines, full acts, inventory PDFs, new signing packages/revisions, lease agreements, templates, backups and bilingual PDFs requires Premium. Existing data remain present; previously created handover entries are viewable but not editable without Premium.
- The plans screen presents only Free and Premium. The legacy Personal grant structure remains for backward-compatible tests; it is not offered for sale. Free is eligible for ads, but the only ad SDK/configuration is the debug-only opt-in demo banner (Free preview; hidden in Premium). No live ads, purchases or Play Console changes.
- In the developer-Premium APK only, Settings → Preview Free simulates the restricted plan without granting store entitlement; the switch is also available on the offline gate to return to the developer Premium test state.
- The Premium lease editor offers 12 translated topics for adding explicitly agreed user-authored conditions. The existing signed `terms` string is used to maintain Android/iOS interoperability. Persistent links among agreement, handover, return and amendments and a full combined package export are a separate future schema task; see `docs/LEASE_PACKAGE_PLAN.md`.
