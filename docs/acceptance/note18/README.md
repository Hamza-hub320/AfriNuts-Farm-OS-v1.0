# Fix note 18

Screenshots on emulator 5556 use an isolated final-FAIL lot with two failed QC rechecks. The fixture header identifies the active role.

- [Owner](owner.png), [CEO](ceo.png), [CFO manager](cfo.png) show Dispose lot.
- [Supervisor](supervisor.png) has no Dispose action.

## CEO-only audit

- FinishedKernelsDetailFragment: disposal now includes Owner; final-QC entry permits Owner and CEO.
- KernelQcDialog: final-QC save override permits Owner and CEO and still requires a typed reason.
- WorkforceFragment: CEO attendance scope selects senior-team employees. Owner already receives the full scheduled list, so this remains unchanged.
- UsersListActivity: CEO is a user-list filter, not an access gate.
- SessionManager.isCEO(): exact-role helper. Existing callers explicitly include Owner where appropriate.
