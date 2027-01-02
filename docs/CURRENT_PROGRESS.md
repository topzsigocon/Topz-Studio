# Current progress — v0.39.1

v0.39.1: compile fix in Heal.kt (CI log). From now on the JVM checks run with `-language-version 1.9` (the CI's Kotlin 1.9.22 rules), which reproduces this error.

# Previous batch — v0.39.0

v0.39.0: Healing brush + Spot heal (Retouch tool). HealTest 5 methods pass on a JVM. 0.38.0 New brush… confirmed on the phone by screenshot. Not run on a device.

# Previous batch — v0.38.0

v0.38.0: New brush… in the brush library. 0.37.5 MP4 length fix confirmed on the phone (24.9 s for the 25 s option). Not run on a device.

# Previous batch — v0.37.5

v0.37.5: MP4 length follows the chosen time. 0.36.0 MP4 export and Replay confirmed working on the OPPO A72 (user files checked with ffprobe / ffmpeg: valid H.264, decodes, correct content). Not run on a device after this change.

# Previous batch — v0.37.4

v0.37.4: Guides icon in the top bar, chip removed from the brush panel. 0.37.3 quick colour card (Swatches / Mix) confirmed on the phone by screenshot. Not run on a device.

# Previous batch — v0.37.3

v0.37.3: quick colour card split into Swatches / Mix tabs; duplicated block from 0.37.2 removed. Not run on a device.

# Previous batch — v0.37.2

v0.37.2: quick colour card: recent colours debounced, Full picker button visible. Not run on a device.

# Previous batch — v0.37.1

v0.37.1: quick colour card now opens above the button (was off-screen). Not run on a device.

# Previous batch — v0.37.0

v0.37.0: quick colour pop-up (QuickColorUi). Not run on a device.

# Previous batch — v0.36.0

v0.36.0: MP4 time-lapse, history replay, number boxes + CMYK/HSV readout. 0.35.4 (ghost outline fix) confirmed by the user. Needs a device test: MP4 (encoder differences between phones), replay.

# Previous batch — v0.35.4

v0.35.4: ghost outline after transforming a soft selection fixed (TransformSession.begin). Next agreed: package 14 rest (MP4 time-lapse, stroke replay) + number boxes on the colour sliders and CMYK/HSV readout.

# Previous batch — v0.35.3

v0.35.3: removed the brush library "All" tab (paged by group), 10+ more ready palettes. User confirmed 0.35.2 Select subject on canvas is okay.

# Previous batch — v0.35.2

v0.35.2: Select subject edits on the canvas (PaintView.SubjectPainter + overlay). Not run on a device.

# Previous batch — v0.35.1

v0.35.1: Select subject refinement (edge snap, holes, specks, hand edits). 0.35.0 was tested on the phone by the user: smooth, needed refinement.

# Previous batch — v0.35.0

v0.35.0: package 16 (Select subject, u2netp via ONNX Runtime). Needs a device test: model import, speed on the OPPO A72 (Snapdragon 665, 4 GB), quality on real photos.

# Previous batch — v0.34.0

v0.34.0: palette stage 3 (colour spaces). The picker swatch fix of 0.33.2 was confirmed on a device by the user.

# Previous batch — v0.33.2

v0.33.2: swatch visibility fix in FlowLayout (vector/MainActivity.kt). Awaiting device check.

# Previous batch — v0.33.1
Owner asked (Dec 31): "wala ba talagang presets na kulay ang swatches at palette?" The presets existed but were hidden behind a menu and the Palettes tab started empty. Now the ready-made palettes are always shown in the Palettes tab (tap a colour to use it, "＋ Add" keeps one in the project) and the Swatches tab has a 7 x 12 standard colour grid. Not run on a device. v0.33.0 notes follow.

# Previous batch — v0.33.0
Pro palette, stage 2 of 3: project palettes. Pure Palettes.kt (PalettesTest 6 methods pass on a JVM), palettes stored in the .topz file (palettes.txt entry, optional, so old files and old apps still open), Palettes tab in the colour picker. Owner reported 0.32.0 green and saw the new palette. Stage 3 next: export colour space + gamut warning. Not run on a device. v0.32.0 notes follow.

# Previous batch — v0.32.0
Pro palette, stage 1 of 3 (owner request Dec 29–30): pure ColorMath (ColorMathTest 8 methods pass on a JVM) and a new colour picker (workspace/ColorPickerUi.kt) replacing the old wheel dialog. Stage 2: project palettes (named, saved in .topz, import / export incl. .gpl). Stage 3: colour-space export (sRGB, Display P3, Adobe RGB, Rec. 2020) and gamut warning. Not run on a device. v0.31.0 notes follow.

# Previous batch — v0.31.0
Owner tested 0.30.x on device: Actions replay on one layer and the folder batch (12 pictures) both worked. They could not find the results at first (subfolder "Topz Actions" inside the chosen folder). Actions v2 added: skip _edited pictures, JPEG quality, where-saved message + Open folder, ready-made actions, edit step values, save/import action files. Next (owner request): pro-grade colour palette in the painting editor, in stages. v0.30.1 notes follow.

# Previous batch — v0.30.1
Build fix: ActionsUi used a non-existent DocumentsContract function (CI: Unresolved reference buildChildDocumentsUriForTreeDocument); now buildChildDocumentsUriUsingTree. The core tests of 0.30.0 ran before the app failed. v0.30.0 notes follow.

# Previous batch — v0.30.0
Package 13: Actions and batch. Pure engine (ActionStep / ActionStore / ActionRunner, ActionsTest 12 methods pass on a JVM), blur code moved into Adjust.blurPixels (shared), UI in workspace/ActionsUi.kt (record, steps editor, play on layer / all layers / folder). Not run on a device. v0.29.9 notes follow.

# Previous batch — v0.29.9
Layer-mode vector editor made safe against the system ending the app (owner chose it first, Dec 29): the editor keeps a copy of the layer (vec_layer_pending.json) every time it goes to the background; after a restart it reads the copy back, and the painting workspace finds the layer again by its position. Not run on a device. v0.29.8 notes follow.

# Previous batch — v0.29.8
Owner tested 0.29.6 (direct save works; the first try at 72 DPI failed once, later all DPIs worked) and asked how to change the file name. Added a "Save as" name prompt before every vector export. Not run on a device. v0.29.7 notes follow.

# Previous batch — v0.29.7
Owner Dec 29: after Save in the picker the app jumped back to the painting view (not the vector editor) and the file was 0 KB. Cause found: the vector editor in layer mode keeps its data in a static bridge (VectorBridge); when the system ends the app process while the picker is open, the editor restarts with an empty bridge and closes itself, so the picker result is lost. Direct save to shared storage (0.29.6) apparently failed on the device, so the picker was used; 0.29.7 shows the real error and cuts the bitmap size limit from 40 to 16 MP to lower memory use. Not run on a device. v0.29.6 notes follow.

# Previous batch — v0.29.6
Export saved empty files at low DPI even in 0.29.5 and no toast appeared (owner, Dec 29): the file picker result never reached the editor. Exports now go straight to shared storage with MediaStore (no picker); the picker is only a fallback. Not run on a device. v0.29.5 notes follow.

# Previous batch — v0.29.5
Fix: vector editor exports (PNG, JPEG, .vdt) were saved as 0 KB while the app said "Saved" (owner report Dec 29). Likely cause: the write job was kept only in memory while the file picker was open; if the editor was recreated meanwhile it was lost but "Saved" still showed. Now the data is written to a cache file first and copied after the picker returns; empty or failed results show "Failed". Not run on a device. v0.29.4 notes follow.

# Previous batch — v0.29.4
Live text warp (owner request Dec 28): Edit → Warp text… with 9 shapes incl. Circle (round text) and a Bend slider that shows on the canvas while dragging; the text stays editable. Warp is also used by Convert text to curves and by SVG export. Pure maths verified on a JVM (TextWarpTest 8). Not run on a device. v0.29.3 notes follow.

# Previous batch — v0.29.3
Bug fix for the Edit strokes live preview (owner: it changed only after the drag). Not run on a device. v0.29.2 notes follow.

# Previous batch — v0.29.2
Faster live preview for editing vector brush strokes (owner confirmed the 0.29.1 preview lagged). Not run on a device. v0.29.1 notes follow.

# Previous batch — v0.29.1
Live preview for editing vector brush strokes (owner request after testing 0.29.0: vector brush, fonts and font import worked on the device). Not run on a device. v0.29.0 notes follow.

# Previous batch — v0.29.0
Package 17 (Vector Brush layer) and the font pack / font preview batch. Not run on a device; pure logic verified on a JVM (VectorBrushTest 9, FontPackTest 4). v0.28.3 notes follow.

# Previous batch — v0.28.3
Panel batch (owner screenshots, Dec 26): Toolbox / Palette width-following content and bottom height grip (Dockable.enableBottomGrip, toolbox fitCells, palette auto columns, Settings width sliders). Not run on a device. v0.28.2 notes follow.

# Previous batch — v0.28.2
UI polish batch (owner screenshots, Dec 25): brush library tabs (scrolling built-in row, highlight, groups button) and fading edges on the vector editor panels. Not run on a device. Version 0.28.1 notes follow.

# Previous batch — v0.28.1
Fix batch. The CI log of the 0.28.0 upload showed two causes: (1) GifWriterTest used javax.imageio (not on the Android unit-test classpath) — replaced by an in-test GIF decoder (LZW, palette, delays, loop extension); (2) Retouch / Brush.retouch / StrokeRenderer clone parameters unresolved because 0.27.0 had not been uploaded (the update.zip files are incremental). This package is cumulative from 0.26.0. Lesson recorded in docs/NEXT_STEPS.md: unit tests must use only APIs that exist on Android (no javax.*, java.awt).

# Previous batch — v0.28.0
Batch P3 (Tips Plan package 14, first part: time-lapse). The builds of v0.24.0–v0.27.0 all passed (owner, Dec 25). New: core `timelapse/GifWriter.kt` (pure GIF89a encoder: looping, 3-3-2 palette with ordered dithering, own LZW with table reset) and `TimelapseMath` (sample / fit / thin / framesFor); app `workspace/Timelapse.kt` (session folders in private storage, JPEG frames, thinning at 900, GIF export); `PaintView.thumb`; WorkspaceActivity: debounce-free throttle `timelapseTick`, File → Time-lapse recording… dialog, GIF export through the file picker. 11 new Filipino strings (819 keys). Not run on a device.

# Previous batch — v0.27.0
Batch P2 (Tips Plan package 11, retouching). New: core `drawing/Retouch.kt` (pure: dab weight, alpha-weighted separable box blur, `apply` for 7 modes with selection mask, clone source and alpha lock); `Brush.retouch` (runtime only, not saved); `StrokeRenderer` retouch mode (`direct` layer painting like smudge, `retouchDab`, clone reads a snapshot of the layer taken at the first dab, offset passed as `cloneDx / cloneDy`); `PaintView` Tool.RETOUCH (mode, clone source, aligned offset, marker, messages); WorkspaceActivity Retouch tool button, panel with sliders, mode chips, Set / Clear source. 26 new Filipino strings (808 keys, no duplicates). Not run on a device.

# Previous batch — v0.26.0
Batch P1 (Tips Plan package 10, live adjustments). New: core `drawing/Fx.kt` (pure: `FxSpec` data class with encode / decode, `Fx` with 10 adjustment types, parameter ranges, `map`, `apply` over an IntArray, labels); `PaintLayer.fx` (part of `LayerState`, so undo and duplicate carry it); `PaintDocument.composite` applies the stack through a temporary region bitmap (`fxRegion`), `bakedCopy`, `bakeFx` with `BakeEntry` (undoable), `mergeDown` uses the baked upper layer and refuses a lower layer with live adjustments; `TopzFile` writes / reads "fx" (old files and old apps ignore it); `PsdFile` bakes the stack into the exported pixels; WorkspaceActivity: Adjustments… chip, list dialog, add menu, edit dialog with live sliders. 21 new Filipino strings (792 keys, no duplicates). Not run on a device.

# Previous batch — v0.25.0
Batch V6 (Tips Plan package 9, second part: selection tools). New: core `vecedit/SelectOps.kt` (pure: redmean colour distance, `same`, `matches` for 7 modes, `selectSame`, `selectByColour`, `invert`); VecCanvas `selectSame / selectByColour / invertSelection / selectActiveLayer`; Edit → Select… menu with a remembered colour tolerance. 15 new Filipino strings (770 keys). Not run on a device. Select Subject (offline AI / classical) belongs to the painting editor and is still open.

# Previous batch — v0.24.0
Batch V5 (Tips Plan package 9, first part: full-colour trace). The v0.23.0 build passed (owner, Dec 24). New: core `vecedit/ColorQuant.kt` (pure k-means: deterministic farthest-point start, palette sorted by frequency, transparent pixels excluded, `stackMask`), `Trace.runColors` (stacked layers, optional skip of the main colour), `VecCanvas.traceColors` + shared `commitLevels`, Trace panel: Full colour checkbox, Colours slider 2–16, Leave out the main colour. 3 new Filipino strings (755 keys). Not run on a device.

# Previous batch — v0.23.0
Batch V4 (Tips Plan package 7, second part: Appearance). New: core `vecedit/Appearance.kt` (pure `AppItem`, `Appearance.move/below/above/label`); `VObj.ap` (saved as "ap", copied for undo); `Render.itemPaint` and draw order (below items, base fill, base stroke, above items, arrowhead); SVG `itemSvg`; `copyStyle`, Styles JSON, Recolor and `usedColours` include the extras; Edit → Appearance… menu in MainActivity (add fill/stroke below/above, colour, width, opacity, move, duplicate, delete, clear). 15 new Filipino strings (752 keys, no duplicates). Not run on a device.

# Previous batch — v0.22.0
Batch V3 (Tips Plan package 7, first part: global colours, Recolor, isolation). Owner's CI run of 0.21.1 passed. Already present before: Styles, custom palette, Blend, Contour, Put inside shape (PowerClip). New:
- Core `vecedit/ColorOps.kt` (pure): hsv / fromHsv (exact round trip on a 17^3 colour grid), `shift` (hue degrees, saturation and brightness added), `gray`, `invert`, `distinct` (most used first), `retarget` (a global colour changed: tied objects still showing the old colour follow, the others lose the tie).
- Model: `GSwatch`, `Doc.swatches` (saved as "sw"), `VObj.fillG / strokeG` (saved as "fg" / "sg"), `VObj.dim` (isolation flag, copied for undo, never saved). Old files load unchanged.
- `Render.drawAll(c, doc, fadeIsolated)`: faded to 25 % only on screen; exports pass false.
- VecCanvas: `isolate / exitIsolation / isolating` (pickable() ignores dimmed objects; undo / redo clear stale flags when not isolating; page change exits isolation), `addSwatch / renameSwatch / deleteSwatch / applyGlobal / updateSwatch`, `usedColours`, `recolor`.
- MainActivity: Edit menu: Global colours…, Recolor…, Isolate selection, Exit isolation; status-bar chip "Isolate"; Filipino strings (737 keys, no duplicates).
- JUnit `ColorOpsTest` (28 checks) for CI.
Next in package 7: Appearance panel (several fills and strokes per object) and Object / Colour style upgrades.
Status: written, syntax-checked, pure logic tested on JVM; the app part has not run on a device.
Earlier batch (v0.21.0 / 0.21.1):
Batch V2 (Tips Plan package 8, vector helpers). Already present before: Align (selection / page), Distribute, Step and repeat, Duplicate (fixed 5 mm). New:
- Core `vecedit/Layout.kt` (pure): `SmartGuides.snap` (three anchors per axis of the moving rectangle against left / centre / right and top / centre / bottom of every other rectangle, nearest within tolerance wins, guide lines merged per position), `Layout.alignToKey`, `Layout.distributeSpacing` (fixed gap, key or first unit stays), `Layout.cycle`, `Dimension.build` (dimension line, two extension lines, two 45° ticks, label position and a readable angle in (-90, 90]), `Connector.route` (straight or elbow between facing sides, centre to centre when overlapping).
- VecCanvas: smart guides inside the Move drag (page edges and up to 400 objects as targets, 6 screen px tolerance, pink lines), `selectCycle`, `alignKey`, `distributeSpacing`, `duplicate(dx, dy, copies)`, tool DIMENSION (`dimensionUp`: grouped lines + text with the length in the document unit), `connect(elbow)` (a normal path, not live).
- MainActivity: status-bar chip "Smart" (saved), Align menu cycles selection / page / key (back-most) / key (front-most), Edit menu: Duplicate with offset…, Select next / previous object; Arrange menu: Equal spacing…, Connect two objects…; Dimension tool hint and offset dialog; Filipino strings.
- JUnit test `LayoutTest` (45 checks) added for CI.
Status: written, syntax-checked, pure logic tested on JVM; NOT run on Android.
Earlier batch (v0.20.0):
Batch V1 (Tips Plan package 7, vector shaping, Vec.Draw editor). New:
- Core `vecedit/CurvaturePen.kt` (pure): anchors (smooth / corner) -> Bezier handles. Smooth anchor tangent = bisector of the unit directions in and out, handles a third of the chord on each side (no overshoot with uneven spacing); the two ends of an open path mirror the neighbour's handle across the chord's bisector (arc-like); a corner has no handles; closed paths are smooth all round.
- Core `vecedit/WidthProfile.kt` (pure): flatten a node path, width points (fraction along the path + full width, eased with smoothstep, no overshoot, ends stay at the base width unless a point sits on them, circular for closed paths), put / remove / nearest / frame, and `outline` = filled loops of the stroke (round / square / butt caps, round or bevel joins).
- Core `vecedit/FaceSampler.kt` (pure): which regions (set of covering shapes) a drag touches.
- `VObj.wpos / wval` (copied, saved as "wp" / "wv" in the vector JSON; old files unaffected). `Render.widthLoops / widthPath`: the stroke is drawn as a filled outline (screen, PDF, PNG); `Export.svg` writes the fill without stroke plus a separate filled outline path.
- VecCanvas: tools CURVATURE, WIDTH, BUILDER (modes M_CURVE, M_WIDTH, M_BUILD); `widthPreset(0..4)`; Shape Builder uses the existing boolean path ops (touched faces merged, every selected shape minus the merged area stays); `builderErase`. Boolean results drop width points. MainActivity: hints, long-press menus. Filipino strings added.
- JUnit test `VecEditTest` (63 checks) added so CI runs it.
Status: written, syntax-checked, pure logic tested on JVM; NOT run on Android.
Earlier batch (v0.19.0):
Batch L1 (Tips Plan package 4, painting layer tools). Already present before this batch: alpha lock, clipping to below, layer masks. New:
- Core `drawing/FloodCore.kt` (pure): flood region on a plain ARGB array (same algorithm as before), runs <-> mask, `expand` (square grow, never into pixels that are not allowed). `FloodFill.region/fill` now take a `source` bitmap (colours are read from it, the result is painted on the active layer) and `expand`.
- `PaintLayer.reference` (+ `LayerState.reference`, `PaintDocument.referenceLayer()`, `setReference()` = one undo step, at most one per document), saved as "reference" in the .topz layer list; a duplicate is never a reference.
- PaintView: `fillSample` (LAYER / REFERENCE / ALL = flattened picture) and `fillExpand` used by the Fill tool and the Magic wand; clear message when Reference is chosen but no layer is marked.
- Workspace: layer options chip "Reference: on/off", ★ before the name in the list, Fill panel and Wand bar chips "Sample" and "Expand", tip text; Filipino strings.
Not done from the plan: ColorDrop by dragging the colour (the Fill tool already fills on tap), gap closing for leaky outlines.
Status: written, syntax-checked, flood maths tested on JVM; NOT run on Android.
Earlier batch (v0.18.1):
Batch D2 (Tips Plan package 3b, rulers):
- Core `guide/Ruler.kt` (pure): `Ruler.Line` (infinite), `Circle`, `Ellipse` (rotated) with `project`, `distance`, `handles`, `drag`, `move`, `nearestHandle`, `default`; `RulerType`; `DrawingGuides.ruler` (saved).
- PaintView: ruler object (position not saved, reset with the document); Edit ruler mode drags a handle or the whole ruler; otherwise a stroke that starts within 36 dp of the ruler is locked: every point (including the end point and the recorded QuickShape points) is projected onto it; QuickShape is skipped for locked strokes; hold-to-pick is off while editing the ruler; ruler drawn in gold with handles while editing (outside the canvas too).
- Workspace: Guides dialog "Ruler" section; brush panel chips "Edit ruler: on/off" and "Reset ruler"; Filipino strings.
Status: written, syntax-checked, geometry tested on JVM; NOT run on Android.
Earlier batch (v0.18.0):
Batch D1 (Tips Plan package 3a, symmetry + grids; rulers split off to 0.18.1):
- Core `guide/Guides.kt` (pure): `Symmetry` (copy k of a point and of the tip angle; modes off / mirror V / mirror H / quad / radial n / kaleidoscope n; centre = canvas centre), `GridLines` (square or isometric lines clipped to the canvas, min spacing 8 px, line cap), `DrawingGuides` (settings, summary, map round trip).
- BrushEngine: `StrokeRenderer(..., symmetry)` paints every copy of each dab in the same stroke (one buffer, one undo step, end taper covers copies); pixel brush supported; smudge not mirrored.
- PaintView: passes the symmetry for brush and eraser; draws the grid (faint gold) and symmetry axes (dashed gold) under the zoom/rotate transform, clipped to the canvas, never painted or exported.
- Workspace: brush/eraser panel chip "Guides: <summary>" opens Drawing guides (mode, segments, grid type, spacing, show lines, Turn all off); saved in preferences (guide_*); Filipino strings.
Status: written, syntax-checked, pure logic tested on JVM; the engine change and drawing are NOT run on Android.
Earlier batch (v0.17.0):
Batch Q1 (Tips Plan package 2, shape snap):
- Core `shape/ShapeRecognizer.kt` (pure): recognises a line (straightness within 6 % of its length, snaps to exact horizontal / vertical within 4°), circle, ellipse (axis angle from the principal axis, radii from the half-ranges), rectangle (4 corners at about 90°, long side first, snaps to axis within 6°), triangle and four-corner polygon; closed strokes that overshoot their start are cut where they return to it. Everything else (arcs, waves, zigzags, figure-8, tiny strokes) is left as drawn. `constrain()` = 45° line / circle / square; `outline()` gives points 2 px apart.
- PaintView: records the stroke while drawing; a timer that restarts whenever the pen really moves (4 dp tolerance) snaps the stroke when it fires: the drawn stroke is rolled back and the perfect shape is painted with the same brush (smoothing off) as a stroke that stays open until the finger lifts, so it is ONE undo step; a second finger while it is held applies constrain().
- AppSettings.quickShapeMs (Off / 0.45 / 0.65 / 0.9 s); Settings → Drawing row + note; Filipino strings.
Status: written, syntax-checked, recogniser and settings tested on JVM; touch behaviour NOT run on Android.
Earlier batch (v0.16.0):
Batch G1 (Tips Plan package 1 + stabiliser):
- Core `gesture/TapGestures.kt` (pure): recognises 2/3-finger taps (all fingers lift within 300 ms, no finger moves more than 24 px) and a still hold (500 ms); `GestureAction` (Off/Undo/Redo/Pick colour). `AppSettings` gained twoTap, threeTap, longPress, stabiliser (0/20/40/60/80 %) with validation, `KEYS`, `copyFrom`, `smoothing()` helper.
- PaintView: feeds raw pointer events to TapGestures; taps run only with the brush, eraser, smudge and hand tools (fill / select / picker act on touch-down, so a tap would undo their own result); the stroke started by the first finger is rolled back before undo/redo; hold-to-pick rolls back the dab and picks the colour under the finger; stabiliser raises the stroke smoothing of any brush.
- Settings screen: new Gestures and Drawing sections; Filipino strings added (fil.tsv, 8 entries).
Status: written, syntax-checked, pure logic tested on JVM; touch behaviour NOT run on Android.
Earlier batch (v0.15.0):
Batch U1 (pro-grade UI): 
- Core `settings/AppSettings.kt` (pure): stylusOnly, palmMs (0/1.5/2.5/4 s), autosaveSec (0/10/20/60); fromMap snaps values to allowed options and falls back to defaults for damaged data.
- Workspace: sectioned Settings dialog (choice rows with gold-selected buttons), settings stored in SharedPreferences "topz" (set_*), applied to PaintView (palm rejection time) and autosave scheduling; File menu regrouped; chips min height 40 dp.
Status: written and syntax-checked; AppSettings tested on JVM; NOT compiled or run on Android.
Next UI ideas: original icon set, docked panels instead of dialogs, customizable toolbar/quick bar, gesture settings (two/three-finger tap), tablet/landscape polish, onboarding.
