# Fix 37 — Warehouse reconciliation

Base `505484c345f7d68551c283c17e2e2f67bb43bf46`.

## Findings

The authenticated Firestore read showed RCN-A-05-1 full with batch 21. The lot had five confirmed parts, each 18 bags / 1,440 kg, and the movement audit and notification event for part 5 were present. Owner and tablet local databases held an older empty bin with a later device timestamp. Both warehouse snapshot handlers rejected the server state based on that timestamp.

## Confirm path

- The local transaction claims the bin, confirms the part and records the movement audit.
- The sync queue uploads `farms/{farm}/warehouse_parts/{partId}`, `warehouse_locations/{code}`, `location_moves/{moveId}` and the RCN batch location in `rcn_quality_batches/{batchId}` when the split is complete.
- The warehouse notification Cloud Function closes the corresponding `warehouse_notification_events/{eventId}`. The client does not write the event state.
- The queue persists writes and schedules sync. No missing server write was found for part 5.

## Resolution

Both warehouse location listeners now accept server-confirmed state regardless of device clock skew, while protecting unsynced local changes and queued writes. Existing stale local bins reconcile on the next authenticated server snapshot. No manual bin edits or production data writes were made.

Bin cards use a smaller minimum width and height, with horizontal scrolling for wider rows and wrapping grade text. Focused unit tests cover snapshot eligibility and pending-write protection. Debug assembly passed. Emulator databases showed the occupied bin after installing the fix. The full test suite remains unverified because of pre-existing test compilation errors.

No Firestore rules, indexes or Cloud Functions changed. Install the updated APK to apply the fix.
