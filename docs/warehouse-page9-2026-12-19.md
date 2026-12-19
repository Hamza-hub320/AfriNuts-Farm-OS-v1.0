# Warehouse Page 9 — 2026-12-19

Base: `ab1e305af2a69a3fe7cc2ed4288d7b1fb9bbf16f`.

## Changes

- Farm OS Warehouse opens to five zone summaries, with bay lists, paged rack grids, inline search, combined filters, and grouped lot parts.
- The shared Plant header, green selected tab and role-scoped bottom navigation remain in use. Management gets the setup FAB; driver and field roles do not get the map.
- Setup supports generated bay modules and individual bins, locked programme, practical capacity defaults, audit and queued Firestore writes. Empty locations can be blocked or deleted without clearing stock. Rack plates can be printed after saving.
- Stage 2 pallet release remains per bin and checks the preceding stage.
- The debug-only simulation is in memory and is never uploaded. Its 6,720 bins represent 10,066,800 kg practical capacity.

## Verification

- Debug APK assembled and installed on Pixel 10 emulator.
- Focused tests: 15 passed across WarehouseProgrammeTest, WarehouseLocationMergeTest, WarehouseSplitPlannerTest, WarehouseSupervisorOverrideTest, StagingDestinationTest and SyncPermissionPolicyTest.
- Reproduce focused tests: `./gradlew -I gradle/warehouse-verification.gradle :app:testDebugUnitTest :app:assembleDebug --offline`.
- Full `./gradlew :app:testDebugUnitTest --offline` does not compile existing tests: missing ProfitAnalytics and UserEntity.canAccess, and outdated RevenueEntity constructors/accessors.
- Pixel preview covers the summary, bay navigation, split-lot search and setup sheet. Preview navigation is synthetic; it does not establish production role access or persistence.

Preview screenshots: [summary](acceptance/warehouse-page9/warehouse-final-summary.png), [add bay](acceptance/warehouse-page9/warehouse-final-setup.png).

## Not verified

- Live 65D030 part 5 and the 11/22, 13,200 kg reconciliation; no production stock was changed.
- Real management creation, duplicate rejection, cross-account sync, blocked-task recovery, print completion and Stage 2 release on physical devices.
- Tablet layout and all role combinations on signed-in accounts; the emulator session was a Forklift Operator.
- Firestore listeners still load the farm's location records into the local cache. The UI pages visible rows and racks; remote reads are not paged.
- One atomic bay save supports up to 499 bins plus its audit write. Bay count has no design-capacity ceiling.
- The separate bins-layout framework file was not available locally; the supplied brief and shared wireframe were reviewed.

## Required setup

No Firestore rules, indexes, Cloud Functions or portal deployment changes. Build/install the Farm OS APK:

`./gradlew :app:assembleDebug`

`adb -s <device> install -r app/build/outputs/apk/debug/app-debug.apk`
