# Warehouse notification Phase B

## Deployment for Hamza

The Android build alone cannot send FCM messages. Deploy the rules and functions to
**afrinuts-farm-os**, the project in app/google-services.json. This requires a
Blaze billing plan, permission to deploy Cloud Functions, Firestore rules,
Eventarc and Cloud Scheduler, and permission for the function service account
to send FCM messages. Enable the Firebase Cloud Messaging API if it is disabled.
The Firebase CLI may prompt to enable the required Google Cloud APIs and grant
service-account permissions. Review those prompts with the project administrator.

From the repository root, using Node.js 22 and the Firebase CLI:

```sh
npm ci --prefix functions
npm test --prefix functions
firebase login
firebase projects:list
firebase deploy --project afrinuts-farm-os --only firestore:rules,functions
```

The deployment creates Firestore event handlers in us-central1 and a Cloud
Scheduler reminder job. Verify successful deployment of `deliver`, `remind`,
and the source handlers in the Firebase console. No composite index is required
by the notification queries. This command also deploys the repository's
existing Firestore rules, so review the full rules diff before deploying.

Install the updated Android build on both devices. Sign in as a Forklift
Operator and a Supervisor, grant notification permission on Android 13+ and
allow the Warehouse tasks notification channel. Check that each active user has
an entry under `farms/{farmId}/warehouse_push_tokens`. Trigger a putaway
from another device, lock the driver device, then tap the notification. Confirm
that the Warehouse task is highlighted and that confirming the move closes the
event on both devices. Test a blocked task and an unconfirmed task at 15 minutes.
Driver and Supervisor reminders repeat at 15, 30 and 45 minutes, then stop.
Blocked tasks notify both immediately and do not run a reminder clock. Opening or dismissing a banner
does not complete the task. Resync and restart to check deduplication.

## Local verification

```sh
npm test --prefix functions
firebase emulators:exec --only firestore --project demo-afrinuts-warehouse 'node functions/test-rules.cjs'
firebase emulators:exec --only firestore,functions --project demo-afrinuts-warehouse 'node functions/integration-emulator.cjs'
./gradlew assembleDebug
```

The emulator deliberately suppresses FCM sends. Real locked-screen delivery,
sound, vibration and tap behavior require deployed services and two devices.
Events are keyed by trigger, batch and part. Unblocking closes the blocked event
and creates a fresh ready event with its own clock. Android keeps separate
per-user push and banner delivery ledgers for the same event. Server confirmation
follows physical movement or the processing-pick confirmation, not a seen flag.
Tokens are scoped to the active user and installation. Logout attempts removal
before sign-out, and server-side user changes remove tokens for suspended or
reassigned users. Offline logout cannot guarantee immediate server deletion.

## Reminder invoker deployment errors

The scheduled `remind` function is Gen 2. Its Scheduler job invokes the
underlying Cloud Run service with an OIDC service account. The job's service
account needs `roles/run.invoker` on that service. The deployer needs
`run.services.setIamPolicy` to configure the binding. If the CLI reports
that permission denied, a project administrator can deploy the function
once, or grant the deployer `roles/run.admin` on the existing service
while deploying. Remove temporary access afterward. Do not make it public.

Identify the actual service and caller first:

```sh
PROJECT=afrinuts-farm-os
REGION=us-central1
gcloud functions describe remind --gen2 --region "$REGION" --project "$PROJECT" --format='value(serviceConfig.service)'
gcloud scheduler jobs describe firebase-schedule-remind-us-central1 --location "$REGION" --project "$PROJECT" --format='value(httpTarget.oidcToken.serviceAccountEmail)'
```

Use the last component of the service resource name for SERVICE and the
returned email for SCHEDULER_SA. An administrator can grant the narrowly
scoped invocation binding:

```sh
gcloud run services add-iam-policy-binding "$SERVICE" --region "$REGION" --project "$PROJECT" --member="serviceAccount:$SCHEDULER_SA" --role=roles/run.invoker
gcloud run services get-iam-policy "$SERVICE" --region "$REGION" --project "$PROJECT"
```

If deployment instead reports `iam.serviceAccounts.actAs`, grant the
deployer `roles/iam.serviceAccountUser` on the specific service account
named in the error. If Scheduler itself returns 403, verify its Google-managed
service agent has `roles/cloudscheduler.serviceAgent` in the project.
The service agent and the job's OIDC account are different identities.
Check the exact deployment error before granting permissions.

References: [Google Cloud Scheduler authentication](https://docs.cloud.google.com/scheduler/docs/http-target-auth),
[Cloud Run functions authentication](https://docs.cloud.google.com/functions/docs/securing/authenticating),
[Firebase scheduled functions](https://firebase.google.com/docs/functions/schedule-functions).
