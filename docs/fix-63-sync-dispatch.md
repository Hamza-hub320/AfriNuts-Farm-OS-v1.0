# Fix 63

Base `bbd773936b42ae2d0a39868e983cdaab03556d7f`.

## Diagnosis

The existing Firestore rules permit active CEO and Owner writes. The emulator
confirmed both, and confirmed that a Supervisor can update an assigned finding
while reassignment and another Supervisor's update are denied. The old mapper
omitted all four assignment fields. A newly uploaded finding without an owner
cannot satisfy the Supervisor rule. Merge retains existing remote fields, so
the omission alone does not explain a CEO denial or every Supervisor denial.
The original error label hid the collection. The worker now logs collection,
document, action, local role and owner-field presence without logging owner
details. The precise live CEO denial remains unverified.

The portal previously required identical strings between the offer, current
assignment and approval audit. Documented full and short lot forms can differ,
causing the projection to omit an otherwise approved lot. The projection now
compares complete canonical references. It still requires an ACCEPTED offer,
current assignment and matching approval audit. No invoice, revenue or Bulk
record grants approval. The live state of LOT-CONV-8238A4 could not be checked
because the Firebase CLI session had expired. Its precise live drop condition
remains unverified. No additional offer status was established as approved.

All Warehouse roles now use the same projection. Lookup failures remain
unavailable, and confirmation rechecks the projection. Physical bin checks and
the existing dispatch movement determine exported status. No financial records
are modified. The projection can still include historical approved offers;
the app requires an occupied Dispatch bin before confirming.

## Deployment order

1. No Room migration, Firestore rules deployment or Firebase Functions
   deployment is required for these changes.
2. In the buyer portal repository, copy
   `integrations/portal/warehouseDispatch.ts` to
   `netlify/functions/warehouseDispatch.ts` and
   `integrations/portal/lib/dispatchEligibility.ts` to
   `netlify/functions/lib/dispatchEligibility.ts`. Commit and deploy the
   portal to production through its linked Netlify site. Keep the existing
   Firebase Admin environment variables. Verify the function appears in the
   successful deploy's Functions list.
3. From the Farm OS repository run `./gradlew assembleDebug`. Install with
   `adb install -r app/build/outputs/apk/debug/app-debug.apk` on a device
   using the same signing key. If the signature differs, use the matching
   signed build. Preserve the existing app data.
4. As CEO, open Sync Center and tap Sync now. Capture the before/after counts
   and any remaining named errors. Check assigned findings in the portal and
   the Supervisor's own update. For denied writes, use
   `adb logcat -s AutoSyncWorker` to inspect the diagnostic metadata.
5. Compare DSP-C01-01-1 as CEO and Supervisor. Capture the phone action row
   and check offline lookup behaviour. Confirm dispatch only after verifying
   the physical shipment. Check the empty bin, Exported status and unchanged
   invoice and Bulk.

## Verification

The debug build, focused Android unit tests, projection tests and Firestore
emulator rules tests passed. The full unit-test task has pre-existing
compilation failures in older tests referencing missing classes and methods.
Live Firebase data, portal deployment, device sync, physical dispatch and
before/after screenshots were not verified.
