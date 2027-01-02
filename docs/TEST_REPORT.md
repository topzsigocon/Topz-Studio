# Test report — v0.29.3 (real results only)
0.39.1: HealTest (5 methods) ALL PASS on a JVM compiled with -language-version 1.9 (which also reproduces the 0.39.0 CI error). Android files syntax-checked only.
0.39.0: HealTest (5 methods: blemish on a gradient disappears and the outside stays untouched; a brighter source takes the tone of the surroundings but keeps its texture; large area on the coarse grid; nothing / everything marked; spot-heal source picking) ALL PASS on a JVM. Syntax check clean on PaintView, WorkspaceActivity, Retouch, HealOps. The PaintView code (mask drawing, layer pixel reads, undo) is Android code: NOT compiled or run on a device.
0.38.0: New brush (Android dialog code, cannot be unit-tested on a JVM). Syntax check clean on WorkspaceActivity. NOT compiled or run on a device. 0.37.5 MP4 (25 s option) checked from the phone file: 24.9 s, 597 frames, H.264 272x480.
0.37.5: VideoMathTest (now 5 methods incl. shortDrawingsAreSlowedDown) ALL PASS on a JVM. Syntax check clean on Timelapse. MP4 files from the phone (0.36.0) checked with ffprobe/ffmpeg: H.264 High, 272x480, 24 fps, decode without error. NOT run on a device after the length change.
0.37.4: top-bar Guides icon (View code). Syntax check clean on WorkspaceActivity. NOT compiled or run on a device.
0.37.3: QuickColorUi tabs (View code). Syntax check clean; the only declaration of each local was checked by reading. NOT compiled or run on a device.
0.37.2: QuickColorUi changes (View code). Syntax check clean. NOT run on a device (position was seen working on the phone in 0.37.1).
0.37.1: popup position change in QuickColorUi (View code). Syntax check clean. NOT run on a device.
0.37.0: QuickColorUi is Android View code, cannot be unit-tested on a JVM. Syntax check clean on QuickColorUi and WorkspaceActivity. NOT compiled or run on a device.
0.36.0: VideoMathTest (4 methods: size alignment, time stamps / rates, YUV of white, black, red, blue and transparent, plane sizes) ALL PASS on a JVM. Syntax check clean on Mp4Writer, Timelapse, PaintView, WorkspaceActivity, ColorPickerUi. NOT compiled against the Android media APIs (no SDK); MP4 encoding, replay and the number boxes are NOT run on a device.
0.35.4: change in TransformSession.begin (Android Bitmap/Canvas code, cannot be unit-tested on a JVM). Syntax check only. NOT run on a device.
0.35.3: PalettesTest (6 methods) ALL PASS on a JVM with the 17 presets (>= 7 colours each, unique names, survive saving). Syntax check clean on WorkspaceActivity and Palettes. The brush library change is NOT run on a device.
0.35.2: no new pure logic (SubjectMaskTest unchanged, 11 methods pass). Syntax check clean on SubjectUi and PaintView. The on-canvas painting, overlay, pinch zoom while editing and the non-modal panel are NOT run on a device.
0.35.1: SubjectMaskTest now 11 methods (added: guided filter moves a soft edge onto the picture edge, holes and specks, hand-edit stamp/override, base with everything off equals threshold): ALL PASS on a JVM. Syntax check clean on SubjectUi. Guide is the grey level of the picture (an edge between two colours of equal brightness is not snapped). UI not run on a device.
0.35.0: SubjectMaskTest (7 methods) ALL PASS on a JVM. Pipeline check with the real u2netp.onnx through onnxruntime (desktop): Kotlin prepare -> model -> Kotlin finish on a synthetic picture: inside the subject 100 % > 50 %, outside 0 %. Model: input "input.1" 1x3x320x320, 7 outputs 1x1x320x320, the first is used. Syntax check clean on SubjectUi, PaintView, WorkspaceActivity, Selection. NOT compiled against ONNX Runtime Android (no SDK), NOT run on a phone.
0.34.0: ColorSpacesTest (8 methods: white/black kept, sRGB identity, sRGB red in Display P3 = 234/51/35 ±2, round trip in all spaces, pure wide green is outside sRGB, sRGB colours never leave wider spaces, typed same-space colour exact, .gpl header names the space): ALL PASS on a JVM. Syntax check clean on ColorPickerUi. UI not run on a device.
0.33.2: FlowLayout height fix, syntax-checked only; needs a device check (swatches visible in Swatches/Palettes tabs; vector editor panels unchanged).
0.33.1: ColorMathTest now 9 methods (added standardGrid: 7 rows of 12, greys white to black, many distinct, all opaque): ALL PASS on a JVM. Syntax check clean on ColorPickerUi. UI not run on a device.
0.33.0: PalettesTest (6 methods: store round trip with odd names and garbage, .gpl write / read incl. foreign files and bad lines, HEX list and automatic file detection, add / remove / replace / duplicate / move, sorting and search, unique names and presets): ALL PASS on a JVM. Syntax check clean on Palettes, TopzFile, PaintDocument, ColorPickerUi, WorkspaceActivity. NOT tested: .topz write / read of palettes.txt (needs Android), the Palettes tab UI, import / export files, colours from the picture, undo / redo in the picker.
0.32.0: ColorMathTest (8 methods: HSV / HSL / CMYK round trips over 220 colours, known values, HEX parse and format incl. bad input, harmony hues, tints / shades / blend / monochrome, WCAG contrast): ALL PASS on a JVM. Syntax check clean on ColorPickerUi and WorkspaceActivity. NOT tested: the whole picker UI (tabs, square touch, sliders sync, HEX typing loop guard, FG / BG swap and persistence, bottom no-dim dialog, Pick from canvas), contrast text.
0.31.0: ActionsTest now 15 methods (added ready-made actions valid and saved, specs / clamping, edited-name check): ALL PASS on a JVM. Syntax check clean. NOT tested: new dialogs (folder options, ready-made, edit values), Open folder intent, .topzactions save / import, JPEG quality. Owner device test of 0.30.x: replay on one layer OK, folder batch of 12 pictures OK.
0.30.0: ActionsTest (12 methods: step encode/decode and rejection of bad steps, store round trip with odd names and garbage lines, unique names, colour steps equal direct Adjust, invert twice, selection coverage, flips, 4 x rotate, layer mode skips, resize fit and no enlarge, blur on flat areas and with zero coverage, curves): ALL PASS on a JVM (object Adjust compiled without the Android classes). Syntax check clean on Actions, Adjust, ActionsUi, WorkspaceActivity. NOT tested: all of ActionsUi (dialogs, recording hooks, play on layers, folder picker and DocumentsContract reads / writes, EXIF, JPEG on white, progress dialog), AdjustSession.computeAction on a real layer, undo of a played action, memory on big folders, any device run.
0.29.9: layer-mode recovery: syntax check clean; needs a device test (end the app from the recent list or with Developer options > "Don't keep activities" is NOT enough, the process must die): not run.
0.29.8: Save as name prompt: syntax check clean, not run on a device.
0.29.7: error toast + 16 MP limit: syntax check clean, not run on a device.
0.29.6: direct MediaStore save: syntax check clean, not run on a device.
0.29.5: export fix is UI/IO code: syntax check clean, not run on a device (needs Android).
0.29.4: TextWarpTest (8 methods): ALL PASS on a JVM. Syntax check clean on Model, Render, VecCanvas, MainActivity. NOT tested: the dialog, redraw speed on long text, JSON round trip of tw/ta (org.json needs Android), SVG output in another app, anything on a device.
0.29.3: threading fix in the Edit strokes dialog only; syntax check clean, no new unit test (it needs Android). Check on the phone that the picture follows the slider while it is dragged.

## 0.29.2
0.29.2: VectorBrushTest now has 10 test methods (added smallerCanvas), all pass on a JVM. The matrix / small-canvas preview paths use Android bitmaps and were not run: check on the phone that the quick picture matches the exact one after release (position, size, rotation), and that fast dragging on a layer with many strokes is smooth.

## 0.29.1
0.29.1: UI / threading change only (VBPreview, one live edit dialog). Syntax check clean, fil.tsv unique keys; no new unit test (it needs Android bitmaps). Owner reported that the 0.29.0 build passed and that vector brush layers, font import and the text-dialog fonts work on the device. Needs a look on the phone: slider drag speed on a layer with many strokes, Cancel restoring the picture, Apply then Undo / Redo, the dialog fading.

## 0.29.0
0.29.0: new VectorBrushTest (9 test methods: bounds, scale+move, rotation, size clamp, symmetry strokes, recolour/restyle, hit testing, packing, copies) and FontPackTest (4 methods: safe names incl. path traversal, zip detection, font headers, display/sample) pass on a JVM. Not covered by any test (needs Android): replaying strokes through StrokeRenderer, undo of VStrokeEntry / VBEditEntry, `.topz` write/read of `vbrush/N.json` (uses org.json), the layer panel UI, the font picker, importing a real zip. Syntax checks clean on all touched files; fil.tsv has 852 unique keys.

## 0.28.3
0.28.3: UI-only (vector MainActivity: Dockable bottom grip, toolbox cell fitting, palette columns, settings sliders; 3 new fil.tsv keys, 823 unique). Syntax check clean; no unit test covers views, no device run. Needs a look on the phone: narrowing to the minimum, dragging the bottom bar, palette on the right edge, flipping the palette to the top/bottom edge and back, the ▾ flyout of both panels.

## 0.28.2
0.28.2: UI-only changes (WorkspaceActivity brush library tabs, vector AdaptiveScroll fading edges, 1 new fil.tsv key). Syntax check clean; fil.tsv has 820 unique keys; no unit test covers views. Behaviour on a device is not verified.

## 0.28.1
CI log of the 0.28.0 upload (not built, fixed here): `GifWriterTest` did not compile (javax.imageio unresolved) and the app did not compile because 0.27.0 was missing from the repo. 0.28.1: GifWriterTest rewritten with its own GIF decoder (5 test methods, 22 checks incl. per-frame delay); passes on the JVM via the JUnit shim, including the random-noise images that reset the LZW table. A scan of core/src/test for javax / java.awt / ImageIO found nothing else. The full build is verified only by CI.

Previous batch:
# Test report — v0.28.0 (real results only)
CI: the owner reported that the builds of v0.24.0, v0.25.0, v0.26.0 and v0.27.0 all passed (Dec 25).
v0.28.0 batch (JVM, Kotlin 2.0.21): GifWriterTest (5 test methods, 20 checks) — the encoder output is decoded with the JDK's own GIF decoder (javax.imageio): signature, header size and trailer; 2-frame red / blue animation decodes to the right colours; 12 frames; the frame delay (25 cs) is read back from the graphic control extension and the looping extension is present; random-noise images of 7 sizes (1x1, 2x1, 3x3, 17x13, 64x64, 100x75, 200x120) fill and reset the LZW table and decode within the palette error; flat areas, a checkerboard, a transparent pixel shown on white; a flat 200x200 frame is under 3 KB; TimelapseMath sample / fit / thin / framesFor — all pass via the JUnit shim. Filipino dictionary: 819 keys, no duplicates. Syntax check over WorkspaceActivity, Timelapse, PaintView, GifWriter: no syntax errors. NOT tested (needs Android): saving JPEG frames, thinning at 900, the throttle, the dialog, GIF export through the file picker, speed and memory of a long export, how the dither looks on a real drawing.

Previous batch:
# Test report — v0.27.0 (real results only)
CI: results of v0.24.0, v0.25.0 and v0.26.0 not reported yet.
v0.27.0 batch (JVM, Kotlin 2.0.21): RetouchTest (5 test methods, 27 checks): dab weight falloff (centre, hard core, edge, outside, soft brush, zero radius); dodge lightens the centre and leaves the outside alone; burn darkens; strength scales; transparent pixels untouched; saturate / desaturate; alpha kept; a selection mask of nothing changes nothing and a half mask protects its half; blur evens out a checkerboard and leaves a flat colour alone; sharpen pushes an edge apart; box blur keeps a flat colour and does not darken edges of transparent pixels; clone copies the source, half strength mixes, no source / transparent source changes nothing, clones onto transparent pixels, alpha lock refuses transparent pixels; every mode has a name — all pass via the JUnit shim. Filipino dictionary: 808 keys, no duplicates. Syntax check over BrushEngine, Brush, Retouch, PaintView, WorkspaceActivity: no syntax errors (type errors only on CI). NOT tested (needs Android): the dabs on a real layer, undo of a stroke, clone offset and marker position on screen, the tool panel, speed with big brushes.

Previous batch:
# Test report — v0.26.0 (real results only)
CI: the v0.25.0 and v0.24.0 build results have not been reported yet.
v0.26.0 batch (JVM, Kotlin 2.0.21): FxTest (4 test methods, 26 checks): default parameters leave the colour unchanged for brightness, levels, hue, warm/cool and vibrance; every type has parameters; brighter / darker; levels; invert (and twice = identity); black & white (equal channels, 0 % keeps); sepia ordering; posterize with 2 levels; threshold both ways; warm and cool; hue 180 turns red into cyan; vibrance lifts a dull colour more than a vivid one; stack order matters; an adjustment switched off is skipped; alpha is kept and transparent pixels untouched; empty stack; encode / decode round trip, garbage rejected, out-of-range values clamped, missing parameters filled — all pass via the JUnit shim. Filipino dictionary: 792 keys, no duplicates. Syntax check over WorkspaceActivity, PaintDocument, TopzFile, PsdFile, Fx: no syntax errors (type errors only show up on CI). NOT tested (needs Android): compositing with adjustments, region drawing with masks and clipping, bake and its undo, merge down, saving and loading "fx", PSD export, the dialogs, speed on big canvases.

Previous batch:
# Test report — v0.25.0 (real results only)
CI: the v0.24.0 build result has not been reported yet.
v0.25.0 batch (JVM, Kotlin 2.0.21): SelectOpsTest (3 test methods, 21 checks): colour distance (identical, black-white, near and far colours, symmetry), same with none values and tolerance, all seven select-same modes on a five-object set, select by colour (fill or outline, strict and tolerant), invert (normal, empty, all) — all pass via the JUnit shim. Filipino dictionary: 770 keys, no duplicates. Syntax check over VecCanvas and MainActivity: no syntax errors. NOT tested: the Select menu, the tolerance dialog, behaviour with groups, hidden or locked objects, undo.

Previous batch:
# Test report — v0.24.0 (real results only)
CI: the owner reported that the v0.23.0 build passed (Dec 24).
v0.24.0 batch (JVM, Kotlin 2.0.21): ColorQuantTest (3 test methods, 15 checks): three-colour image with noise and transparent pixels gives 3 colours sorted by frequency, red first, counts add up to the opaque pixels, same colour same index, deterministic; fewer colours than asked collapses (2 colours when asked for 8), k=1, all-transparent input; stacked masks for rank 0, 1, 2 — all pass via the JUnit shim. Filipino dictionary: 755 keys, no duplicates. Syntax check over Trace, VecCanvas, MainActivity: no syntax errors (CI will find type errors). NOT tested: `Trace.runColors` on real bitmaps (needs Android), the preview, the dialog, the result on photos and logos, speed on large pictures.

Previous batch:
# Test report — v0.23.0 (real results only)
v0.23.0 batch (JVM, Kotlin 2.0.21): AppearanceTest (2 test methods, 13 checks): below / above split, move within a group, move stops at the ends, crossing the base in both directions, bad index, deep copy of an item, label text — all pass via the JUnit shim. Filipino dictionary: 752 keys, no duplicates. Kotlin syntax check over Model, Render, VecCanvas, MainActivity: no syntax errors (missing imports and type errors are only found by CI). The v0.22.0 CI result has not been reported yet. NOT tested: the Appearance menus, drawing and SVG of the extra items, saving and loading "ap", undo, Styles and Recolor with extras.

Previous batch:
# Test report — v0.22.0 (real results only)
CI: the owner reported that the v0.21.1 build passed (Dec 23): the R-class fix worked and all unit tests (VecEditTest, LayoutTest and the earlier ones) passed on the real runner.
v0.22.0 batch (JVM, Kotlin 2.0.21):
- ColorOps (ColorOpsTest, 28 checks): hsv of red / green / blue / grey / black; rgb -> hsv -> rgb exact over a 17x17x17 grid; hue +120 / +240 / -120 / +360; saturation -1 gives grey; brightness -1 gives black; brightness +1 gives full value; grey has no hue to shift; alpha kept by shift, gray and invert; gray of white / black / red; invert twice is the identity; distinct (most used first, capped, empty, ties); retarget (follows when tied and unchanged, tie dropped when recoloured since, other swatch and untied slots untouched, empty fill): ALL PASS. All three JUnit classes also re-run through a JUnit shim: PASS.
- Filipino dictionary: 737 keys, no duplicates.
- Kotlin syntax check over VecCanvas, MainActivity (vector), Model, Render: no syntax errors (does not detect missing imports or type errors; CI will).
- NOT tested: the Edit-menu dialogs, applying and editing a global colour on real objects, saving and loading "sw" / "fg" / "sg", isolation (fade, locking, undo while isolated, drawing while isolated), Recolor on gradients and mesh fills.
Earlier results (v0.21.1 report):
# Test report — v0.21.1 (real results only)
First real CI run (GitHub Actions, `./gradlew testDebugUnitTest`, owner's log of Dec 23): the whole project, including the 0.12.0 – 0.21.0 code, COMPILED (`:core:compileDebugKotlin`, `:app:compileDebugKotlin`: only warnings). 5 unit tests ran, 4 passed (including VecEditTest, 63 checks) and LayoutTest failed with NoClassDefFoundError: the Android library build removes classes named `R` and my rectangle class was called `R`. Fixed in 0.21.1 by renaming it `Box`; the same 45 checks re-run on the JVM: PASS. Not yet confirmed by CI.
Earlier results (v0.21.0 report):
# Test report — v0.21.0 (real results only)
v0.21.0 batch (JVM, Kotlin 2.0.21):
- Layout / smart guides / dimension / connector (LayoutTest, 45 checks): far objects do not snap; snap on one axis only when the other is out of range; left-edge snap and centre-to-centre guides; guides span both objects; the nearest candidate wins; lines from two objects at the same position merge into one; align to key leaves the key still and all edges coincide afterwards for all six modes; bad key = no move; fixed-gap distribution with first or middle key, vertical, overlapping objects; cycle forward / back / wrap / from nothing; Dimension: length, 5 lines, parallel and offset by the given distance, extension lines start on the points and overshoot, readable angle for both directions, label next to the line, negative offset on the other side, zero length -> null; Connector: straight, elbow, stacked, aligned (collapses), overlapping, reversed: ALL PASS. First run had 2 failures, both wrong expectations in my tests (a label at the same height as its neighbour gives three guides, not one; a left edge that also has a nearer right-edge match snaps there); the code was right and the tests were corrected. Earlier suite (VecEditTest, 63) re-run through a JUnit shim: PASS.
- Filipino dictionary: 708 keys, no duplicates.
- Kotlin syntax check over VecCanvas, MainActivity (vector), Layout.kt: no syntax errors (does not detect missing imports or type errors).
- NOT tested: the drag with smart guides on a device (feel, tolerance, performance with many objects), drawing of the pink lines, the Dimension tool's text placement after rotation, creating a connector from two real objects, menus and dialogs.
Earlier results (v0.20.0 report):
# Test report — v0.20.0
v0.20.0 batch (JVM, Kotlin 2.0.21):
- Curvature pen / Width profile / FaceSampler (VecEditTest, 63 checks): anchors kept; collinear handles at smooth points and horizontal tangent at a peak; first and last segment symmetric about the chord bisector; two anchors stay straight; a corner has no handles and an end next to a corner stays straight; collinear points give a straight curve; closed path all smooth and wraps; empty / single / duplicate / full-reversal input gives no NaN. flatten: line, circle perimeter within 1.5 of 2πR, closed result has no repeated start, single node -> null. widthAt: base when empty, ends stay base, exact at a point, monotone with no overshoot, taper ends exact, closed wrap continuous. put / remove / pointNear: sorted insert, move within 1.2 %, snap to the ends, closed wrap. frame / nearest. outline: butt = L*w, round caps add a disc, square caps add w/2 per end, taper area equals the integral of the width, the end really narrows, closed gives two loops with ring area ≈ perimeter*w, L-shape area and bevel <= round, degenerate -> empty. FaceSampler: signatures, a diagonal drag over two squares touches 3 faces in order, samples lie in their face, empty drags, revisits not duplicated: ALL PASS (also run through a JUnit shim).
- Filipino dictionary: 690 keys, no duplicates ("Width" and "No region found" already existed and were kept).
- Kotlin syntax check over VecCanvas, MainActivity (vector), Model, Render: no syntax errors (does not detect missing imports or type errors).
- NOT tested: everything that touches Android classes — Path boolean ops in Shape Builder, drawing of the width outline, SVG output of a width path, saving / loading "wp"/"wv", the three tools' touch handling, hit sizes (26 dp for width handles, 22 dp for curvature anchors), long-press menus.
Earlier results (v0.19.0 report):
# Test report — v0.19.0
v0.19.0 batch (JVM, Kotlin 2.0.21):
- FloodCore (tests/Fl.kt, 17 checks on a 20x12 grid: inside of a closed ring is exactly 48 px with the right bounds, outside, seed on a line, seed outside the canvas, tolerance 0 vs 20 on a grey pixel, a gap leaks, allowed mask, runs<->mask round trip on random data, expand 1 / 2 / 99 give 80 / 120 / whole canvas px, expand never enters disallowed pixels, single pixel expand 2 = 5x5, region read from another picture, too-small array): ALL PASS.
- Earlier suites re-run: Ruler (29), Guides (23), ShapeRecognizer (33), settings + gestures (30), Filipino dictionary (a duplicate "Reference" key I had added was caught and removed): ALL PASS.
- Kotlin syntax check over PaintView, WorkspaceActivity, FloodFill, FloodCore, PaintDocument, TopzFile: no syntax errors (does not detect missing imports or type errors).
- NOT tested: FloodFill with real Bitmaps, the .topz write / read of the new "reference" field (needs org.json / Android), undo of setReference, the new chips and layer star on a device, performance of Expand on large canvases (about 3 passes over w x h booleans).
Earlier results (v0.18.1 report):
v0.18.1 batch (JVM, Kotlin 2.0.21):
- Ruler (tests/Ru.kt, 29 checks: line foot of perpendicular, infinite line, degenerate line; 500 random points projected onto a circle and onto a rotated ellipse all lie on the shape; centre point stays finite; handle counts and positions; every drag rule incl. zero-length refusal and radius floor; move; nearestHandle; defaults inside a 1080x1920 canvas; a wobbly 200-point stroke becomes a true circle (error under 0.01 px); DrawingGuides ruler key, summary, round trip, old saved data): ALL PASS. Guides (Gd.kt, 23) and the other suites re-run: ALL PASS. Filipino dictionary: no duplicates.
- Kotlin syntax check over PaintView.kt, WorkspaceActivity.kt and guide/*.kt: no syntax errors (does not detect missing imports or type errors; only a real build will).
- NOT tested: touch handling of ruler editing and locking on a device, the 36 dp lock distance feel, drawing the ruler / handles, interplay with symmetry and QuickShape.
Earlier results (v0.18.0 report):
v0.18.0 batch (JVM, Kotlin 2.0.21):
- Guides (tests/Gd.kt, 23 checks: every symmetry mode maps points correctly; radial 2–12 give n copies at equal radius, all distinct; kaleidoscope 3/5/6/8 give 2n distinct copies and the set mirrors onto itself; segment clamping; tip angle rules; axes; square grid counts and spans; isometric grid has exactly the 30/90/150° directions, stays inside the canvas, no zero-length lines; spacing floor; huge canvas capped; DrawingGuides defaults, summary, round trip, damaged values): ALL PASS.
- Earlier suites re-run and still passing: ShapeRecognizer (Q.kt, 33), AppSettings + gestures (Gs.kt, 30), real fil.tsv (no duplicate keys, now 651 lines).
- Kotlin syntax check over PaintView.kt, WorkspaceActivity.kt, BrushEngine.kt, Guides.kt: no syntax errors. A missing import (hypot) was found by reading the code and fixed; the syntax check cannot detect such errors, so only a real build will confirm there are no others.
- NOT tested: StrokeRenderer with symmetry (needs Android Bitmap/Canvas), on-screen grid and axes, the Guides dialog, performance with 12 or 24 copies on a big canvas.
Earlier results (v0.17.0 report):
v0.17.0 batch (JVM, Kotlin 2.0.21):
- ShapeRecognizer (tests/Q.kt, 33 checks on seeded noisy strokes: slanted and near-horizontal lines, gentle bow rejected, half circle / wave / tiny / too few points rejected, circle with overshoot (centre within 6 px, radius within 8 px), rotated ellipse (radii within 8 px, angle within 0.08 rad), flat ellipse snaps to 0, rectangle starting mid-edge, tall rectangle (long side first, 90°), rotated square, triangle, trapezoid, zigzag and figure-8 rejected, constrain rules, outline closed / on the circle / step about 2 px): ALL PASS. Two real bugs were found and fixed by these tests (overshoot skewed the circle; moment-based radii were 10 % off on a 2.5:1 ellipse).
- AppSettings + TapGestures (tests/Gs.kt, now 30 checks including quickShapeMs): ALL PASS; real fil.tsv still loads without duplicates.
- Kotlin syntax check over PaintView.kt, WorkspaceActivity.kt and ShapeRecognizer.kt: no syntax errors (only unresolved Android types).
- NOT tested: the touch side on a device (hold timing and jitter tolerance, rollback and redraw of the stroke, second-finger constrain, interplay with hold-to-pick and pan/zoom), how real hand-drawn strokes score (the tests use synthetic noise).
Earlier results (v0.16.0 report):
v0.16.0 batch (JVM, Kotlin 2.0.21):
- TapGestures + AppSettings (tests/Gs.kt, 25 checks: two- and three-finger taps, slow and moving touches rejected, one and four fingers ignored, hold timing, hold cancelled by movement or a second finger, bad pointer ids, recovery after cancel, new settings defaults / parsing / disallowed actions / round trip / old prefs still load / smoothing rule and cap): ALL PASS.
- Se.kt (old AppSettings checks) still passes; I2.kt on the real fil.tsv (now 632 lines, no duplicate keys): ALL PASS.
- Kotlin syntax check over PaintView.kt + WorkspaceActivity.kt: no syntax errors.
- NOT tested: touch handling on a device (timing feel, conflict with pan/zoom/rotate, rollback of the first finger's dab, hold-to-pick), the Settings rows on screen.
Earlier results (v0.15.0 report):
Run in the authoring environment (JVM, Kotlin 2.0.21):
- BrushGroups pure logic (tests/G.kt, 20 checks: clean, validation, uniqueness, reserved names, ordering): ALL PASS.
- Kotlin syntax check over :core + WorkspaceActivity/PaintView/CurveView: no syntax errors reported (unresolved-reference noise from missing Android SDK is expected and ignored).
- Geo.nearestOnSeg + splitSeg (tests/V.kt, 10 checks on a line and a cubic: nearest-t recovery, new node on curve, both halves stay within 1e-5 mm of the original curve, line split has no handles): ALL PASS (android classes stubbed).
- ThemePalette audit (tests/Th.kt): every text/background pair used by the UI passes WCAG 4.5:1 in both Day and Night (accent text on bar: Day 6.58, Night 9.84; bright gold fill vs white bar 2.10 as a non-text accent); Mode.fromKey defaults to Day: ALL PASS.
- Kotlin syntax check over :core + all :app sources: no syntax errors; no unresolved Theme tokens. res XML files parse and style names are unique.
- I18n (tests/I.kt 12 checks + tests/I2.kt on the real fil.tsv: 606 entries load, no malformed lines or duplicate keys, lookups for plain, "…", symbol-prefixed and "Label: value" strings, user names untouched): ALL PASS.
- Kotlin syntax check over :core + all :app sources: no syntax errors.
- Geo.bendSeg (tests/V.kt, 14 more checks for a line and a curve at t=0.2/0.5/0.75: point follows the drag within 0.01 mm, anchors unchanged, zero drag unchanged, finite near t=0): ALL PASS.
- Kotlin syntax check over :core + all :app sources: no syntax errors (0.14.2 change is UI code: no JVM test, behaviour on a device unverified).
- AppSettings (tests/Se.kt, 7 checks: defaults, snapping to options, damaged values, extremes, round trip, labels): ALL PASS.
- Kotlin syntax check over :core + all :app sources: no syntax errors (Settings dialog is UI code; no JVM test).
Earlier versions (not re-run this batch): PSD round-trip + Pillow structure read; curves LUT; Procreate/.abr parsers on the user's two real Procreate brush sets.
NOT tested: TrBuilder overrides (compile/runtime on Android), language switching on a device, quality of the Filipino wording, how Day mode actually looks on a device (spacing/contrast of every screen), live switching (build() rebuild), status-bar icon tint, touch handling of the new add-node mode (VecCanvas), BrushLibrary group persistence (needs org.json/Android), the library dialog UI, any Android build or device run.
