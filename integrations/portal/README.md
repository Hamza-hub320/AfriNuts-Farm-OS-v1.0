# Warehouse dispatch projection

Copy `warehouseDispatch.ts` and `lib/dispatchEligibility.ts` into the buyer
portal's `netlify/functions/` directory, preserving the `lib/` subdirectory.
Deploy with the portal's existing Firebase Admin environment. The endpoint
checks the Firebase ID token, active role and farm membership and returns only
the approved batch, buyer name and offer reference. All Warehouse roles use
this projection. An error blocks dispatch and can be retried on refresh.
