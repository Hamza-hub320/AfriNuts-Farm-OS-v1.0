# Disposal exit acceptance

Captured on Android emulator 5556 in an isolated user with local fixture data. The DCF974 fixture represents an already-disposed 1,590 kg / 72-carton lot in two Held bins. The fresh fixture was disposed through the existing dialog during the test.

- 00: Held map before removal
- 01: two derived disposal PICK tasks
- 02: both Held bins empty
- 03: per-bin confirmation
- 04: Inventory after exit
- 05: one pallet remaining after the first confirmation
- 06: Trace remains DISPOSED
- 07: fresh FAIL lot after disposal
- 08: fresh lot after its first pallet exits

The emulator was offline from the portal. Live sale approval and Firestore propagation were not exercised. Focused JVM tests cover disposal detection, Held-bin selection, non-sale exit classification, split planning and staging destinations.
