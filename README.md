# Topz Studio (working name)

Offline native Android graphics design + digital painting studio (Kotlin, Android 10+, ARM64, no WebView, no INTERNET permission).

**Current state (v0.4):** Phase 1 foundation. Working: new workspace (top bar, canvas, size/opacity sliders, bottom tool bar, layers sheet/dock), brush / eraser / fill / eyedropper / move, pressure, stabilization, palm rejection, zoom & pan, layers with 16 blend modes, stroke-level undo with a memory budget, `.topz` save/open, PNG/JPEG/WebP export, image import as layer, autosave + crash recovery. The Vec.Draw vector engine lives in `core` and opens from the pen-nib button (separate screen for now). Not built yet: more brushes (Phase 2), unified vector + paint canvas, PSD, animation. See `docs/VECTOR_ENGINE.md`.

## Signing (permanent key)
Every APK (debug and release) is signed with `keystore/topz-studio.jks` (alias `topz`), so each new build installs over the previous one. **Keep the repository private and keep a backup of the `.jks`** - a different key means Android will refuse to update and the app must be uninstalled first. Update zips can never replace `keystore/`.

## Build
- GitHub: push to `main` → Actions → **Android CI** → artifact `TopzStudio-debug-apk`.
- Local: `./gradlew assembleDebug` (JDK 17, Android SDK 34).

## Updates by ZIP (`unpack.yml`)
1. Make a zip containing only the changed/new files, in their repo paths (a single wrapper folder is OK).
2. Upload it as `updates/update.zip` (only one zip at a time) — or run **Unpack update** manually.
3. The workflow validates the zip, applies it, builds, and **only if the build passes** commits the changes, removes the zip and uploads the APK.

Rules: nothing is ever deleted unless the zip has a `_delete.txt` (one exact file path per line); `.github/`, `.git/` and `updates/` inside a zip are ignored (workflows must be edited in GitHub directly); path traversal, symlinks, invalid XML/JSON and updates that would remove `settings.gradle.kts`, `gradlew`, the module build files or the manifest are rejected.
Manual run with `commit = false` is a dry run (build only).
