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

When the grant changes during an open editor, keep the user's selection
and unsaved template or lease terms in that editor; disable premium
persistence until access is restored. Never silently substitute another
property or inspection layout. A valid previously saved lease can be
prepared for signatures, signed on separate devices, shared and rendered
as a final PDF even under Free; changing its terms, participants or
attachments or creating a new lease revision requires Premium.
A photo capture or picker already started for an active property can
finish after downgrade. New edits to archived property metadata and
inventory are gated. Draft inspections and existing evidence remain
available independently of the active-property limit.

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
Normal debug builds retain the compile-time development Premium override
and the distinct `.dev` package. `-PrentpdfBillingTest=true` turns off
the override for a separately configured .dev catalog, if needed.

For a **license-tester-only** build of the production package, the explicit
`billingQa` build type (0.7.7) uses the base app ID, debug signature, a
distinct app label/version suffix, a visible warning plus confirmation
before checkout, and no development Premium override. It is not a
release-signed app. After the app and subscription catalog are configured
in Play Console and an account is enrolled in license testing, build
with the matching public key:

    ORG_GRADLE_PROJECT_rentpdfPlayPublicKey="<public RSA key>" ./gradlew \
      -PrentpdfBillingQa=true :app:assembleBillingQa

Use only a license tester account and the Play **test payment instrument**.
A non-tester account could see a real charge; cancel immediately if that
occurs. Google permits license testers to sideload debug-signed builds
with the configured package name. Do not remove any installed production
or development app to resolve a signature conflict. Do not upload
Billing QA as a production release. The normal .dev package and the
production release guard are unchanged. CI builds Billing QA with a
locally generated synthetic public key solely to verify compilation,
feature gates, app identity and signature; it removes that APK instead
of offering it to the user. No real receipt or business key is used.

The owner has deferred Play Console access and live catalog setup. No
subscription is active from this development work. See the official
[Play billing testing guide](https://developer.android.com/google/play/billing/test)
before the eventual license-testing session.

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


## Synthetic QA (no merchant account)

The Android instrumentation suite verifies actual SDK Purchase parsing
and receipt signatures using a generated key, wrong package/product,
pending purchase, corrupted signature and token absence. It stores a
fictional receipt in an isolated encrypted Keystore cache, reopens it,
then verifies tampering, expiry and clear operations fail closed. No
real receipts, licensing keys or production preferences are touched.
