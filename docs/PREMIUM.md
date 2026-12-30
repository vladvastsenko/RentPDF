# Premium — billing, store configuration and verification

## Product boundary

The design already records Free (one active property), future Personal
(one property, proposed €4.99), and Premium (unlimited properties, advanced
and bilingual reports, custom templates, encrypted backup export and the
lease constructor). Receiving, reviewing, signing, returning documents and
final signed PDF exports are always free, as is backup restore. Free
continues to work offline. No ads or direct cloud synchronization are
enabled. On downgrade only new premium operations are gated; user data,
history, existing PDFs and signing evidence are not erased.

## Google Play configuration (not yet activated)

The app uses these stable store identifiers:

- Android production application ID: `fi.vladi.rentpdf`
- Subscription product: `rentpdf_premium`
- Auto-renewing monthly base plan: `monthly` (proposed €2.99/month)
- Auto-renewing annual base plan: `yearly` (proposed €24.99/year)
- Optional free-trial offer: exactly seven days, followed by the regular
  recurring price. Configure eligibility in Play Console. The app
  displays only offers returned as eligible by Play; a normal base plan
  remains available when the trial is unavailable.

Do not sell Personal yet: a durable, cross-device property binding needs a
deliberate entitlement design. No app-local trial counter is used. Do not
configure a public production listing or activate real charges until the
owner approves and the test-track checklist passes.

Set the application's **public** Google Play licensing RSA key as
`rentpdfPlayPublicKey` in a Gradle property (or
`ORG_GRADLE_PROJECT_rentpdfPlayPublicKey` in the build environment). Never
provide a private signing key or service-account credentials. An empty
or invalid public key disables store checkout and grants no paid access.
Normal debug builds retain the compile-time development Premium override.
For a dedicated billing test build, use `-PrentpdfBillingTest=true` to
turn it off. Debug uses a distinct `.dev` package; live store tests must
use a matching Play test app and catalog/key or an authorized test-track
build for the production application ID. The production release guard
remains in force until the owner authorizes release QA.

## Client-side security and offline allowance

Only a completed, nonsuspended subscription obtained from the current
Play ownership query and carrying a valid Play signature, the exact
package, the expected subscription product and a purchase token grants
Premium. Pending purchases are never granted or acknowledged. The app
acknowledges verified purchased subscriptions and reattempts as needed
on subsequent checks. A successful query with no active verified
subscription clears the local grant; suspended purchases are included in
the query so the app does not offer a duplicate purchase. Product prices
and eligible trial phases are fetched, not hardcoded, and are not cached
across sessions. Subscription management is handled by Google Play.

For offline operation, an encrypted private AES-GCM cache authenticated
by Android Keystore stores the signed receipt and local verification
time. The cache is reverified on load, refuses invalid timestamps, and
expires after seven days from the last successful ownership query on a
validated network. Offline queries never extend the window. Resume,
restore and periodic foreground checks refresh ownership; a periodic
clock check also expires stale access. Receipt data and keys are excluded
from RentPDF backups, PDF reports and exchange packages.

**Limitation:** a local signature proves the signed receipt, not the
current server-side expiry. Play can cache ownership information even
when a network is available. The allowance can therefore outlive a
refund/expiry until a fresh store check, and local-only verification
does not withstand a compromised device. Server-side Play Developer API
verification and real-time notifications would be required for stronger
enforcement; they are not being added without approval. The seven-day
offline allowance is a product decision, not a Play-managed trial.

## Cross-platform contract

A common feature entitlement (Free/Premium, and the future property
grant) is separate from billing. The Android store adapter is not
required in portable parsing, signing, backup, PDF, or inspection logic.
A future iOS version will use StoreKit and its own verified transactions
with equivalent feature gates. No transfer of purchases between stores
is assumed; a shared account/receipt verification service would be a
separate opt-in architectural decision. Desktop/browser clients can
review, sign and return without a store purchase.

## Required test-track checks

- No key and invalid key: no purchase button and no paid grant.
- Eligible monthly/yearly options with locally formatted price;
  eligible seven-day offer and ineligible/reinstalled accounts.
- Completed payment, cancellation, pending approval, acknowledgement
  retry, already owned, restore after reinstall and other Android device.
- Renewal, cancellation before billing date, suspension/hold, revocation
  and refund; stale cache, offline operation, time rollback, reboot,
  expiry and recovery with a connection.
- Play unavailable, unavailable item, regional catalog, empty/malformed
  responses, connection timeout; no crash or fabricated Premium.
- Free, Premium and downgraded editor gates; old documents, signatures,
  final PDFs, existing drafts, backup import and independent languages.
- Device test of the actual subscription using a license tester and
  matching app/key; verify the purchase in Play Console after purchase.
