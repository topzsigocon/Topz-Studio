# Vector engine — status against the spec

Origin: the existing **Vec.Draw** repo, used as the foundation of the vector engine only.
Nothing from its UI is meant to survive; `app/…/MainActivity.kt`, `Pop.kt` and `VecCanvas.kt`
are a **temporary host** so the engine can be run and tested until the new Topz Studio workspace exists.

## Layout

| Module | Contents |
|---|---|
| `core` (`com.topz.studio.vector`) | `Model` (Node, SubPath, VObj, Doc, Project, JSON), `Geo` (shapes, Bézier maths), `Render` (canvas drawing, SVG / PDF / PNG export), `SvgImport`, `Trace`, `Pat`, `Fonts` — no View / Activity dependencies |
| `app` | `VecCanvas` (gestures + all editing operations), `Pop`, `MainActivity` — temporary host UI |

Known coupling to fix next: the editing operations (boolean ops, contour, blend, extrude, knife,
node editing, align, group…) still live inside `VecCanvas`, a `View`. They must move into `core`
(an `EditSession` class working on `Doc`) so the new workspace and the painting engine can share them.

## Verified present in the code (read, not yet device-tested here)

Bézier nodes with handles · pen · freehand (with stylus pressure) · node add/delete/smooth/cusp/line/curve/break/join ·
rectangle, ellipse, polygon, star, spiral, basic shapes · move / rotate / scale / skew / flip ·
duplicate, step & repeat · align, distribute · group / ungroup · lock · z-order ·
weld, intersect, exclude, trim, subtract, combine, break apart (via `android.graphics.Path.op`; results are polylines) ·
contour offset, blend, extrude, knife, envelope, mesh fill · linear + radial gradients with a middle stop ·
uniform / fountain / bitmap-pattern transparency masks · clipping (“put inside”) ·
vector text, text on path, text → curves, TTF/OTF import · image objects · bitmap trace (outline + centerline) ·
multi-page documents · SVG export · PDF export · PNG export · SVG import · rulers, guides, grid, snapping.

## Gaps against the spec (to do, in this order)

1. **Pattern fills** — patterns exist only as transparency masks, not as a fill type.
2. **SVG import** — gradients are flattened to the first stop colour; no `<use>`, clipPath, CSS classes, text.
3. **Non-destructive transforms** — transforms are baked into node coordinates; there is no per-object matrix.
4. **Typography** — only size, bold/italic, alignment, letter spacing and line spacing; no kerning pairs or per-character styling.
5. **Boolean precision** — outputs are flattened polylines, (holes of compound shapes are node-editable since 0.14.2).
6. **Undo** — snapshot of every object per step (limit 60); needs command/diff history to meet the memory requirement.
7. **Serialization** — JSON with Base64 bitmaps (`.vdt`); must become the `.topz` container (binary, per-layer chunks) shared with the painting engine.
8. **Colour** — CMYK exists only as a colour-picker input that converts to RGB; documents are RGB-only (no CMYK / grayscale modes). DPI is chosen at export time, not stored in the document.
9. **Layer masks, artboards** — not present (multi-page documents exist). A dedicated measurement tool and smart guides were not found in the code.
10. **Tests** — none yet; engine tests need Robolectric or an instrumented test target because the engine uses `android.graphics`.


## Phase 3: vector layers

A `PaintLayer` can carry a vector `Doc` (`PaintLayer.vec`). Its bitmap is a cache of the vector drawing rendered at canvas resolution (1 canvas px = 1/96 in), so compositing, blend modes, opacity and thumbnails are shared with painted layers. Editing hands the same `Doc` to `MainActivity` in *layer mode* through `VectorBridge`; when the workspace resumes it compares the JSON before/after, re-renders and pushes one undo step (`VecEditEntry`). `.topz` stores `vector/N.json` next to `layers/N.png` (older readers ignore it, damaged vector data falls back to the PNG). `UnifiedExport` flattens a painting into one `Doc` for SVG / PDF export. Known limits: vector editing is a separate screen; the page of a vector layer is locked to the canvas size; the bridge lives in memory only (after a process kill the last autosave is restored).
