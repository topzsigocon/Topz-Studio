# To revisit (kept on purpose, not dropped)
Owner decision (Dec 8): nothing that is missing or limited is removed from the plan. Each item below stays on the list, to be studied again at the right time and built when a good way is found. Status words: OPEN = not built; LIMITED = built with a known limit; UNVERIFIED = built but never run on a device.

## A. Never run on a device (UNVERIFIED) — highest priority
Nothing since 0.11.0 has been compiled or run on Android (no SDK in the authoring environment, phone broken). Affects 0.12.0 – 0.19.0: brush groups, add node / bend / hole nodes, Day/Night theme, Filipino language, Settings screen, gestures + stabiliser, QuickShape, symmetry + grids, rulers, reference layer + fill expand, and the StrokeRenderer symmetry change.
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
- Liquify / Warp, non-destructive adjustment layers and smart objects, CMYK / ICC colour, animation and time-lapse, actions / batch (OPEN).
- PSD: 8/16-bit RGB / gray only, no adjustment layers, masks baked on export (LIMITED). Procreate built-in shape pictures are not in brush files (LIMITED).

## How to use this list
Before starting a batch, check whether it unblocks an item here. When an item is built, move it to CHANGELOG.md and delete it here; when a way is found to do an OPEN item, write the idea under it first and agree it with the owner.
