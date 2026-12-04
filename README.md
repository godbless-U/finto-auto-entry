# Finto Smart Agent — 0.2.0 Pilot

Android 8+ • Kotlin • Local GPS rules • No INTERNET permission • No paid AI service.

**Source project, not a prebuilt APK.** The GitHub workflow builds a debug APK, runs JVM tests and Android lint, verifies its signature and uploads an APK artifact. Actual Finto integration remains experimental and requires on-device validation and employer authorization. No spoofed location, lock-screen bypass, private API or credential capture.

## Build on GitHub (no Android Studio required)

1. Create a new repository (private recommended; stay within the free quota) at <https://github.com/new>.
2. Extract this archive. Upload its **contents**, including `.github/workflows/build.yml`, `app/`, `build.gradle.kts` and `settings.gradle.kts`, to the repository root, not an enclosing directory or a ZIP file. Commit to `main`.
3. Open **Actions → Build Finto Agent APK**. A push to `main` triggers the build. If necessary, choose **Run workflow → main → Run workflow**.
4. After a successful run, open the run and download **FintoSmartAgent-v0.2.0-APK** from Artifacts. Extract the artifact and install `FintoSmartAgent-v0.2.0-debug.apk`. `SHA256SUMS.txt` accompanies it.
5. This is a debug-signed pilot. The debug signing key on different hosted runners may differ; upgrading across builds may require uninstalling the old APK, losing its local settings. For durable updates use a privately held signing key, never commit it.

Persian detailed instructions: [README_FA.md](README_FA.md).
