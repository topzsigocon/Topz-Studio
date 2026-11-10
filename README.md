# TOPZ Studio (working name)

Offline native Android graphics design + digital painting studio (Kotlin, Android 10+, ARM64, no WebView, no INTERNET permission).

**Current state:** Foundation. The vector engine comes from Vec.Draw and is split into `core`; the painting engine, new workspace UI and `.topz` format are not built yet. See `docs/VECTOR_ENGINE.md`.

## Build
- GitHub: push to `main` → Actions → **Android CI** → artifact `TopzStudio-debug-apk`.
- Local: `./gradlew assembleDebug` (JDK 17, Android SDK 34).

## Updates by ZIP (`unpack.yml`)
1. Make a zip containing only the changed/new files, in their repo paths (a single wrapper folder is OK).
2. Upload it as `updates/update.zip` (only one zip at a time) — or run **Unpack update** manually.
3. The workflow validates the zip, applies it, builds, and **only if the build passes** commits the changes, removes the zip and uploads the APK.

Rules: nothing is ever deleted unless the zip has a `_delete.txt` (one exact file path per line); `.github/`, `.git/` and `updates/` inside a zip are ignored (workflows must be edited in GitHub directly); path traversal, symlinks, invalid XML/JSON and updates that would remove `settings.gradle.kts`, `gradlew`, the module build files or the manifest are rejected.
Manual run with `commit = false` is a dry run (build only).
