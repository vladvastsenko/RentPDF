# RentPDF: rental document package

Approved product rules (0.7.16):
- Free: one active property, basic inspection/photo tools and condition/damage PDFs, receiving/reviewing/signing/returning existing files, local history. A validated internet connection is required to work; the bundled manual and disclaimer remain accessible offline. No user content is deleted on loss of connection or access.
- Premium: multiple properties, handover/return records and inventory, comparison, new signing packages, lease builder, advanced and bilingual PDFs, templates, backups. Verified Premium can work offline according to the existing store-proof grace period. Ads are only eligible in Free; actual ads and payments remain development-only/disabled until explicitly configured. The existing Play adapter handles an eligible seven-day offer from the store; there is no resettable local trial.
- Keep legal content neutral: users enter agreed conditions. Never preselect penalties, legal deadlines, deposit deductions, access rights or other legally sensitive terms. The 25-language guided clause picker writes explicit user-entered text into existing LeaseTerms. No wire-format change in 0.7.16.

## Next implementation phase: persistent contract package

This is a proposed architecture, not an already implemented file format. Extend the cross-platform schema deliberately, with backward-compatible readers and independent fixtures before enabling sharing. Existing V1–V4 .rentpdf containers and previously signed snapshots must not be modified.

A lease package should have a stable portable identifier; immutable document references should include document ID, kind, revision and canonical content hash. A handover record is an integral appendix to the specific lease; the return record and comparison are linked to that same lease, not merely to the property name. Preserve separate dates and signer decisions. Explicitly record how an appendix is bound to the agreement: sign the agreement and the appendices independently, and have parties acknowledge the package/appendix references. Do not silently add an attachment to a revision which has already been signed. Do not infer identity or legal effectiveness from a handwritten signature.

Suggested package contents: lease agreement, move-in handover, inventory/photos, amendments, return handover, comparison and exported archive. Keep independent handover documents possible for users with an external contract (Premium creation). Free counterparties can import, review, sign and return received documents online. Keep the offline manual accessible.
