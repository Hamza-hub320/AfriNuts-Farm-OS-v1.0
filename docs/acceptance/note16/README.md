# Warehouse fix note 16

The screenshots use an isolated emulator user and a local five-pallet fixture. Network access was disabled for the fixture, so the Inventory screenshot includes the existing sale-lookup offline notice.

- [Stage 2 release gate](stage2-gate.png) — outstanding staging bins and required override reason.
- [In-process detail](in-process-detail.png) — after releasing all five pallets, the location is Calibration infeed · in process and there is no Putaway action.
- [Inventory location](inventory-wip-location.png) — the same released lot in Inventory.

## Dialog audit

The Stage 2 release gate and Stage date picker now use FarmDialogFragment. Record a stage and FIFO override already use FarmDialogFragment.

The Warehouse sheet now shares the FarmDialog surface, close control and action styles. Its callers include Directed putaway, Directed picking, Confirm dispatch, Move batch, Move one part, Clear location — REJECT, Clear staging — lot packed, Add location, Edit location and Release to calibration. The same shared sheet styles Count packages, Split putaway, Confirm putaway, Pick all bins, Print rack plate, Print labels, Send to Processing and its directed pick confirmation. Delete location uses the existing FarmActionConfirmationDialog with its destructive action styling.

## Verification

The debug build and focused Warehouse split/staging destination tests pass. The full unit-test task fails to compile existing unrelated UserEntity, RevenueEntity and ProfitAnalytics tests. Live portal sale/QC and authenticated Firestore end-to-end checks were not exercised in the offline fixture.
