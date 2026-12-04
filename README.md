# Finto Smart Agent — 0.4.0 experimental pilot

Android 8+ • Kotlin • Local GPS rules • No INTERNET permission • No paid AI service.

**Source project, not a prebuilt APK.** This is an experimental adapter, not verified compatibility with the actual Finto application. No private API, credential capture, spoofed attendance evidence, lock-screen bypass or bypass of organization approval. Use only for truthful attendance and permitted corrections for your own account.

## New in 0.4.0

The official public documentation at https://docs.finto.ir/ provides read endpoints for employees, request configurations, existing requests, groups and reports. The documented POST endpoints retrieve reports/timesheets; no attendance creation or correction request creation endpoint was found. The request-config example includes manual attendance and the request list exposes entry/exit and approval state. No authenticated server call was tested.

The official product page and screenshots show the employee attendance screen and the request list (including manual entry/exit and approval state). The new request form, its accessibility structure, editable date/time controls, button labels and confirmation text were not publicly verified. The new **experimental batch adapter** uses a bounded, preconfigured set of candidate Persian labels and an exact form readback. No manual training is required for this experimental correction adapter. It can only navigate, fill, and click submit if a supported form actually exposes all required, uniquely identifiable controls. Unknown calendar widgets, unlabeled plus icons, extra fields, missing or ambiguous controls, and unclear responses cause it to stop. There is no coordinate tapping or generic guessing. The existing real-time GPS click adapter still requires its original learning and on-device validation.

- Select entry or exit, time, past dates and truthful reason; review the summary and explicitly authorize submission of that batch. The agent launches the installed Finto app and keeps the normal user session and approval workflow. The screen must be unlocked and Finto in the foreground. An authorized account already signed in is necessary. Accessibility must be explicitly enabled by the user. If the screen isn't supported, the request remains local and unsent. This is not a hidden/background server API.
- Date, time, reason, and direction must match the requested record on readback before submit. Each attempted request is recorded locally before clicking; the next request is not processed until a new explicit request-specific success message is observed. An uncertain attempt never automatically retries. UI acknowledgement is NOT independent server confirmation or manager approval; manually review any unclear outcome in the official system. Existing server records submitted elsewhere cannot be checked by this offline app.
- A session stops on timeout, leaving Finto, lock, changed version, service interruption, or return to the agent. It does not resume a previous batch after restart. The GPS observation feature remains local when the screen is locked. The correction adapter does not replace the live GPS learning flow.
- Standalone deterministic tests: 53. Adapter simulations: 14. The latter execute the actual adapter with synthetic Android node and store doubles. No real Finto account, device, Android SDK compile/lint or server submission has been tested. See TEST_REPORT.txt for scope.

## Build on GitHub (no Android Studio required)

1. Create a repository (private recommended; stay within the free quota) at <https://github.com/new>.
2. Extract this archive. Upload its **contents**, including `.github/workflows/build.yml`, `app/`, `build.gradle.kts` and `settings.gradle.kts`, to the repository root, not an enclosing directory or a ZIP file. Commit to `main`.
3. Open **Actions → Build Finto Agent APK**. A push to `main` triggers the build. If necessary, choose **Run workflow → main → Run workflow**.
4. After a successful run, open the run and download **FintoSmartAgent-v0.4.0-APK** from Artifacts. Extract the artifact and install `FintoSmartAgent-v0.4.0-debug.apk`. `SHA256SUMS.txt` accompanies it.
5. This is a debug-signed pilot. The debug signing key on different hosted runners may differ; upgrading across builds may require uninstalling the old APK, losing its local settings. For durable updates use a privately held signing key, never commit it.

Local tests (requires Kotlin compiler and Java): `bash tests/run.sh` and `bash tests/run-adapter-sim.sh`.

Persian detailed instructions: [README_FA.md](README_FA.md).
