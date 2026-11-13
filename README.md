# Topz Studio (working name)

Offline native Android graphics design + digital painting studio (Kotlin, Android 10+, ARM64, no WebView, no INTERNET permission).

**Current state (v0.9.0):** Phase 3 vector layers + Phase 2 painting engine. Phase 1 features (workspace, layers + 16 blend modes, undo, `.topz`, export/import, autosave) plus: 19 built-in brushes in 7 categories with a library (preview thumbnails, custom brushes, duplicate/rename/delete, JSON import/export `.topzbrush`), full brush editor (size, opacity, flow, hardness, spacing, roundness, angle, stroke-follow, scatter, jitter, smoothing, streamline, grain textures, tilt, colour mix, pixel mode), stylus pressure and tilt, smudge tool, tolerance fill, selections (rectangle, ellipse, lasso, magic wand; new/add/subtract, all/none/invert, clear pixels) that limit painting, fill and smudge. **Vector layers (Phase 3):** `+ Vector` in the Layers panel adds a vector layer; `Edit vector` opens the full Vec.Draw editor (pen, shapes, nodes, text, gradients, booleans, …) on that layer and brings the result back into the painting, with undo. Vector layers blend, fade and reorder like any layer, are saved inside `.topz` (`vector/N.json`, plus the rendered PNG), can be rasterized, and SVG files can be imported as a vector layer. File → Export SVG / PDF keeps vector layers as real vectors and embeds painted layers as images. The pen-nib button still opens the standalone vector editor. **v0.9 additions (Phase 4c, brush maker):** in Brush settings, pick any picture (PNG/JPEG/WebP) as the brush tip (use dark ink, light areas or transparency, optional invert) and another as the grain texture; the live preview updates at once. Save to Custom; `.topzbrush` export embeds the images so brushes work on any device. Only use pictures you own or are licensed to use. Procreate/Photoshop brush import is not built yet. **v0.8 additions (Phase 4a):** Adjustments menu (brightness/contrast, hue/saturation/lightness, levels, invert, blur, sharpen) with live preview, limited to the selection, one undo step; Transform tool (move, scale, rotate, flip the layer or the selected pixels, then Apply/Cancel); clipping masks ("Clip to below"). The adjustment dialog fades while a slider is dragged so the picture can be seen, and filters are computed in the background (blur previews on a reduced copy, the final result is full resolution). Blur/sharpen need a canvas of 10 MP or less; SVG/PDF export ignores clipping. **v0.7 additions:** selection changes are undoable; canvas view rotate (twist two fingers, or Move tool → Rotate 90°), mirror and reset; brush end taper (Ink Pen uses it); pixel brush draws continuous lines. **Known limits:** not compiled or run in the authoring environment (no Android SDK) — report any CI error; selections need a canvas of 16 MP or less; smudge/colour-mix are approximations of wet paint; the vector editor is a separate screen (no on-canvas vector handles over paint yet); SVG/PDF export flattens blend modes to Normal; painting on a vector layer is blocked until it is rasterized. Not built yet: masks/clipping/adjustments, PSD, animation. See `docs/VECTOR_ENGINE.md`.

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


## Roadmap

- **Phase 4a (done):** adjustments, transform, clipping masks.
- **Phase 4b:** layer masks (paint on a mask, hide/reveal), curves, PSD import and export (layers, opacity, blend modes).
- **Phase 4c – Custom brush maker (ibis Paint style):** make your own brush from an image or a shape you draw (brush tip), pick a texture image for the grain, preview it live, and save / share it like the built-in brushes (`.topzbrush`, tips and textures embedded). Also import brush tips and grain textures from PNG, Procreate (`.brush` / `.brushset`) and Photoshop (`.abr`) files you own or are licensed to use (not every setting of those brushes can be carried over).
- Later: animation, advanced vector-on-canvas editing, performance and testing pass.
