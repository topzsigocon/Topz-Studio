# To revisit (kept on purpose, not dropped)
Owner decision (Dec 8): nothing that is missing or limited is removed from the plan. Each item below stays on the list, to be studied again at the right time and built when a good way is found. Status words: OPEN = not built; LIMITED = built with a known limit; UNVERIFIED = built but never run on a device.

## A. Never run on a device (UNVERIFIED) — highest priority
Nothing since 0.11.0 has been compiled or run on Android (no SDK in the authoring environment, phone broken). Affects 0.12.0 – 0.20.0 (0.20.0 adds the Curvature pen, Width tool and Shape Builder): brush groups, add node / bend / hole nodes, Day/Night theme, Filipino language, Settings screen, gestures + stabiliser, QuickShape, symmetry + grids, rulers, reference layer + fill expand, and the StrokeRenderer symmetry change.
Way forward: build once on GitHub Actions (android.yml) or a working phone; fix compile errors first, then test each feature with the checklists in TEST_REPORT.md ("NOT tested" lines). Touch timing values (tap 300 ms, hold 500 ms, QuickShape 650 ms, ruler lock 36 dp) need tuning by feel.

## B. Drawing aids
- Snap to grid (OPEN). Idea: snap ruler handles and QuickShape corners to grid points first (low risk); snapping freehand strokes to grid is awkward, study how Procreate "Drawing Assist" and ibis snap behave.
- French curve, perspective (1/2/3-point) rulers, parallel / vanishing guides (OPEN). Needs a ruler type with several handles; the Ruler class already has handles/drag/project, add new subclasses.
- Symmetry centre fixed at the canvas centre; mirror axis angle fixed (LIMITED). Idea: a movable centre handle (same mechanism as ruler handles) and an angle.
- Smudge is not mirrored (LIMITED). Needs one pickup state per copy in StrokeRenderer.
- Lopsided picture tips are rotated, not truly mirrored (LIMITED). Idea: flip the tip bitmap per mirrored copy.
- Ruler position not saved in .topz; one ruler only (LIMITED).

## C. Shapes
- QuickShape: after snapping the shape cannot be dragged to adjust, only constrained (LIMITED). Idea: keep the finger down and let it move an endpoint / corner.
- Triangles / quadrilaterals are not regularised, arcs are never snapped (LIMITED). Idea: add arc, ellipse arc, regular polygon detection; tune thresholds on REAL strokes (tests used synthetic noise only).

## D. Fill and layers
- ColorDrop by dragging a colour onto a region (OPEN). The tap Fill tool exists; the drag-from-swatch gesture needs the colour UI.
- Gap closing for outlines with small gaps (OPEN). Idea: close gaps up to N px (morphological close on the line mask) before the flood; needs a preview of what leaked.
- Expand grows as a square, not a circle (LIMITED). Idea: circular structuring element.
- Reference layer is read as raw pixels (mask and hidden state ignored); flag lost if the layer is merged away (LIMITED).

## E. Language and look
- Filipino wording is machine-drafted and unreviewed; dynamic text and "Label: value" values stay English (LIMITED). Needs a native-speaker pass.
- Day mode: some small elements still use fixed colours (curves graph, brush thumbnails, colour wheel) (LIMITED).
- Remaining pro-grade UI ideas (OPEN): original icon set, docked panels, customisable toolbar, tablet / landscape polish, onboarding.

## F. Bigger features (see Reference Specs doc, Tips Plan tab)
- Offline AI selection / Remove Object with an imported model file (OPEN, package 16); generative AI (OPEN, not decided).
- Vector Brush layer (OPEN, package 17); painting + vector editor merge (OPEN, postponed by owner).
- Liquify / Warp, non-destructive adjustment layers and smart objects, CMYK / ICC colour, animation and time-lapse, actions / batch (built in 0.30.0 for adjustments only, see section AA).
- PSD: 8/16-bit RGB / gray only, no adjustment layers, masks baked on export (LIMITED). Procreate built-in shape pictures are not in brush files (LIMITED).

## How to use this list
Before starting a batch, check whether it unblocks an item here. When an item is built, move it to CHANGELOG.md and delete it here; when a way is found to do an OPEN item, write the idea under it first and agree it with the owner.

## Z. Vector shaping (0.20.0)
- Width tool: miter joins, widths on holes, widths that follow node edits exactly, dashes / arrows with a width profile (LIMITED). Idea: store width points per segment (segment index + t) instead of whole-path fractions; add a profile library (save / apply).
- Curvature pen: live rubber-band preview toward the finger, true curvature-continuous spline (LIMITED). Idea: solve a small tridiagonal system for C2 continuity, add a hover-less preview using the last move point.
- Shape Builder: works on filled shapes only, no stroke splitting, edge-grazing drags can miss a region (LIMITED). Idea: build a real planar arrangement of all selected outlines (same idea as Live Paint) and let the user tap faces and edges.

## Y. Vector helpers (0.21.0)
- Live connectors and live dimensions that follow their objects (OPEN). Idea: store the two uids on the line object and recompute its nodes whenever either object changes (a small "link" list in the Doc, saved in the vector JSON).
- Smart guides: equal-spacing and angle guides, guides while scaling / rotating / drawing, tap-to-choose key object (LIMITED). Idea: extend `SmartGuides.snap` with gap matching between three objects; use a second tap on a selected object to mark it as the key.
- Dimension styles (arrows, text size, precision, angle and radius dimensions) (LIMITED).

## R. Time-lapse (0.28.0)
- MP4 / H.264 export with MediaCodec (better colours, smaller, sound-free but shareable), real stroke replay from the history with speed control, in-app player, per-document recordings stored with the .topz file, selectable older recordings, canvas-size output option, watermark / intro frame, canvas zoom recording (NOT BUILT / LIMITED).

## S. Retouch (0.27.0)
- Healing brush and spot heal (texture-matched blending, e.g. Poisson / gradient-domain), content-aware fill, patch tool, red-eye, liquify / warp, clone from all layers or from another layer, non-aligned clone, dodge / burn range, history brush, frequency separation helper (NOT BUILT / LIMITED). Idea: start with a Poisson-style heal built on the existing clone source, then a patch tool using selections.

## T. Live adjustments (0.26.0)
- Adjustment layers that affect everything below (like Photoshop), per-adjustment masks and selection-limited adjustments, live Curves, Selective colour, Gradient map, Colour balance, LUT presets, smart objects / non-destructive filters (blur, sharpen) (NOT BUILT). Idea: a layer kind with only `fx` and a mask, composited with the canvas below as input.
- GPU path (RenderEffect / shader) so large canvases stay fast; PSD adjustment layers on export (LIMITED).

## Y. Vector brush layer (0.29.0)
- Selections are refused on the layer: record a clip mask (or the selection shape) with each stroke so it can be replayed.
- Re-render in the background with progress; incremental render (only strokes after an edit) and thumbnail caching.
- Rotate strokes drawn with symmetry (needs an angle in Symmetry, or expanding the copies into strokes).
- Per-stroke selection and edit (colour, size, brush of one stroke), reorder strokes, stroke smoothing / simplify, convert a stroke to a vector path (SVG export of brush strokes).
- Smudge and Retouch as recorded operations; alpha lock honoured by the replay.
- Text tool and font use in the painting editor.

## U. Selection (0.25.0)
- Select Subject and other selections on pictures / paint layers (offline AI model with a classical fallback), Select Similar region on a bitmap, Select Sky / background, feather and refine edge (NOT BUILT; package 16). Idea: reuse the Magic wand sampler for the classical fallback and add the model import menu for AI.
- Add / subtract / intersect modes for every select command, compare gradient and Appearance colours, save selections (LIMITED).

## V. Trace (0.24.0)
- Trace presets (logo, photo, sketch, line art), a palette picker (choose or merge the colours before tracing), gradient and shading detection, corner detection, cut-out (non-overlapping) layers (LIMITED). Idea: quantise in Lab space, show the palette as chips and let the user tap to merge or remove colours.

## W. Appearance (0.23.0)
- Gradient / mesh / pattern fills and own dash, cap and join per extra item; per-item blend mode, offset path and live effects (LIMITED). Idea: make AppItem a small style object (fill spec + stroke spec) and reuse the base painter for it.
- Appearance for text, pictures and groups; editing the base fill and stroke inside the same list; applying one edit to every selected object (LIMITED).
- Width-tool strokes and arrowheads for extra strokes (LIMITED).

## X. Styling (0.22.0)
- Global colours shared by the whole project (all pages), with tints (a global colour at 50 %) and spot-colour names (LIMITED). Idea: move the swatch list to the Project object and keep a per-page cache.
- Recolor: reduce to N colours, recolor by colour groups with a live preview, harmony rules (LIMITED). Idea: k-means on the used colours, then a mapping table the user can edit before applying.
- Isolation mode: nested levels, tap a breadcrumb to go up, double-tap a group to enter it (LIMITED).

## Z. Text warp (0.29.4)
- Warped text uses a flat fill only: bring back gradient / stroke / Appearance fills for it.
- Warp output in SVG is a polyline; make smooth curves when a good fitting method is chosen.
- Free envelope / mesh warp on live text (now only the nine presets).
- Warp control inside the text dialog; warp for text in the painting editor.
- Layer-mode recovery: also keep the pending copy in the autosave of the painting, and test restart on a device.

## AA. Actions (0.30.0)
- Record more than adjustments: brush strokes (as replayable vector brush strokes), Transform (scale / rotate), layer fx stack, selection steps, layer operations (merge, add layer, opacity, blend), export steps.
- (Done 0.31.0: share file, ready-made set.) More ready-made actions (sepia needs a colour-matrix step).
- Folder batch: subfolders, file name pattern, watermark step, keep EXIF, progress notification in the background, resume.
- Play on all layers as ONE undo step; a stop button while it runs on layers.
- (Done 0.31.0: edit step values.) Curves steps cannot be edited by number.

## AB. Colour picker and palettes (0.32.0 onward)
- (Stage 2 done in 0.33.0.) Still open: app-wide palette library, swatch alpha, drag to reorder, palette share sheet, Adobe .ase / .aco import, ramp / gradient builder.
- Stage 3 DONE in 0.34.0 (own maths, not the Android ColorSpace API): colour space tab, gamut warning on typed colours, palette .gpl in another space. Still open: export pictures (PNG/JPEG) tagged with a wide-gamut profile, perceptual gamut mapping instead of clipping, soft-proof view of the canvas.
- Not possible without a big library: reading ICC profile files and a true CMYK soft-proof. Working in another space than sRGB means changing the painting engine.
- Alpha / opacity in the picker; use the back colour in tools (gradient end, fill bucket alternative, eraser to back colour); eyedropper loupe; gradient / ramp builder that saves swatches; before / after compare for adjustments; keyboard shortcuts for stylus keyboards.

## AC. Select subject (0.35.0)
- Not built: tap-to-pick an object (needs a SAM-style model such as MobileSAM, heavier), a portrait matting model (MODNet) for softer hair edges, selecting a layer instead of the flattened picture, edge-aware refinement, bundling the model inside the APK, GPU / NNAPI execution.

## AD. Time-lapse and replay (0.36.0)
- Not built: HD video (record larger frames), replay as a video file, stroke-by-stroke replay of brush strokes with their own speed (needs stored stroke data, not only history), adding music, choosing frame rate.

## AE. Healing (0.39.0)
- Built: Healing brush (manual source, like Clone) and Spot heal (source picked automatically). Both heal the whole marked stroke when the finger lifts (Poisson / membrane matching of colour and light; the source's texture is kept).
- Limits: no live preview while painting (only the gold marking); the marked area is limited to about 2 megapixels per stroke; the solver works on a coarse grid for big areas (smooth colours, fine detail comes from the source); spot heal compares colours of the ring around the spot (not texture statistics) and looks up to 3 times the spot size away; transparent pixels are only blended by alpha (not healed); it works on the flattened active layer only (no "sample all layers").
- Not built: Patch tool (select an area, drag to a better place), Content-aware fill / remove object (needs patch-based synthesis or an inpainting model; candidate: LaMa-type model through ONNX Runtime, heavy for 4 GB phones), red-eye, liquify / warp, frequency separation helper, heal from all layers, live heal preview.
