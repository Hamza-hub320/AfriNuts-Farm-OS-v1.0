# Warehouse dispatch projection

Deploy `warehouseDispatch.ts` to the buyer portal's
`netlify/functions/warehouseDispatch.ts` using its existing Firebase Admin
environment. The endpoint checks the Firebase ID token, active role and farm
membership and returns only the approved batch, buyer name and offer reference.
The Android client retains the existing management lookup as a fallback.
