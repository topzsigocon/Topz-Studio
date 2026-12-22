# Current progress — v0.20.0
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
