# Building and Installing the ATON CODE Debug APK

This repository uses GitHub Actions (`.github/workflows/android-debug-build.yml`) to run unit tests and build a **testing-only Debug APK** (`app-debug.apk`) signed with Android's default debug signing configuration. No custom keystore, GitHub Secrets, or production release steps are required.

## 1. How to Trigger the Workflow

The **Android Debug APK Build** workflow runs in two ways:

1. **Automatically on push to `main`**: Any commit pushed or merged into the `main` branch starts a build automatically.
2. **Manually (`workflow_dispatch`)**:
   - Open your repository on GitHub and click the **Actions** tab.
   - Select **Android Debug APK Build** in the left sidebar.
   - Click **Run workflow**, choose the branch (typically `main`), and click **Run workflow** again.

## 2. Where to Find the APK Artifact

1. Open the **Actions** tab in your GitHub repository.
2. Click the completed **Android Debug APK Build** workflow run (green checkmark).
3. Scroll down to the **Artifacts** section at the bottom of the run summary page.
4. Click **`aton-code-debug-apk`** to download the ZIP archive.

Artifacts are retained for **14 days**.

## 3. How to Download and Install on an Android Phone

> **Minimum Android requirement:** Android 8.0 (API level 26) or higher.

1. Download **`aton-code-debug-apk.zip`** from the GitHub Actions **Artifacts** section (either directly on your phone's browser or on a computer and transfer it via USB/cloud drive).
2. Extract the ZIP archive to obtain **`app-debug.apk`** (built from `app/build/outputs/apk/debug/app-debug.apk`).
3. On your Android phone, open your file manager and tap **`app-debug.apk`**.
4. If prompted that your browser or file manager isn't allowed to install unknown apps:
   - Tap **Settings** in the prompt.
   - Enable **Allow from this source**, then navigate back.
5. Tap **Install** and wait for installation to finish.
6. If you previously installed a version signed with a different debug certificate, uninstall the older app first before installing the new Debug APK.

## 4. How to Rebuild After Code Changes

- **If working on `main`**: Commit and push your changes to `main`—GitHub Actions will automatically re-run `:app:testDebugUnitTest` and `:app:assembleDebug` and upload a new `aton-code-debug-apk` artifact.
- **If working on another branch (or re-running without new commits)**: Push your branch, go to **Actions -> Android Debug APK Build -> Run workflow**, select your branch, and start the build manually.
