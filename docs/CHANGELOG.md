# Changelog
- 0.20.0 — Vector shaping (vector editor): **Curvature pen** (tap points and the curve follows: tap a point to switch smooth/corner, tap the first point to close, double-tap to finish; drag a point to move it), **Width tool** (tap the selected path to add a width point, drag it sideways to widen, tap a point to remove; long-press the tool for Taper both ends / Taper the end / Taper the start / Bulge / Uniform; shown on screen, in PDF/PNG and as real outlines in SVG, saved in the file) and **Shape Builder** (select 2+ overlapping closed shapes, drag across the parts to merge them into one shape; long-press the tool to switch to Erase).
- 0.19.0 — Reference layer + smarter fill: layer options → "Reference: on" marks one layer (★ in the list) as the line art; the Fill tool and the Magic wand get "Sample: Current layer / Reference layer / All layers" and "Expand: 0–8 px" (grows the fill under the line edges). The reference flag is saved in .topz and is one undo step.
- 0.18.1 — Rulers: Guides → Ruler → Straight / Circle / Ellipse. Drag the ruler or its handles to place it (Edit ruler on), switch Edit ruler off, and any brush, eraser or smudge stroke that starts near it is held to it (a true line, circle or ellipse). Works with symmetry. Reset ruler chip.
- 0.18.0 — Drawing guides: symmetry (mirror left-right, mirror top-bottom, four-way, radial 2–12, kaleidoscope 2–12 = 2n copies) for the brush and eraser, plus square and isometric grid overlays. Brush panel → "Guides: …". Settings remembered. (Straight / circle / ellipse rulers and snapping follow in 0.18.1.)
- 0.17.0 — QuickShape: draw with the brush or eraser and keep the pen still at the end of the stroke (0.65 s by default) and it snaps to a perfect line, circle, ellipse, rectangle, triangle or four-corner shape; touch a second finger while holding to constrain (45° line, circle, square); lift to finish as one undo step. Settings → Drawing sets the hold time or turns it off.
- 0.16.0 — Quick gestures + stabiliser: two-finger tap = undo, three-finger tap = redo, hold one finger still = pick colour (brush tool), each changeable or switchable off in Settings → Gestures; global Stabiliser (Off/20/40/60/80 %) in Settings → Drawing that smooths every brush (the stronger of it and the brush's own smoothing is used).
- 0.15.0 — Pro-grade UI batch 1: one sectioned Settings screen (Appearance, Language, Stylus & touch, Files & backup, About), File menu regrouped (Export… and Import… submenus), buttons at least 40 dp tall, settings remembered.
- 0.14.2 — Node tool now edits the holes / extra contours of compound paths too: select, drag, add (tap the line), bend, delete, smooth/cusp, convert and close their nodes.
- 0.14.1 — Node tool: drag a line of the selected path to bend it (straight lines become curves; the point under the finger follows it; one undo step).
- 0.14.0 — Language option: English (default) or Filipino, File → Language. About 600 labels translated; anything without a translation stays English.
- 0.13.0 — Day / Night / Follow-system appearance (Day is the default): File → Appearance. Shared colour tokens for the workspace, dialogs, system bars and the vector editor; gold stays visible in Day mode.
- 0.12.1 — Node tool: "Add node by tapping the line" (inserts a node exactly where you tap on the selected path; curve shape unchanged; drag right away to move it).
- 0.12.0 — Brush groups (organizer) for custom brushes. See CURRENT_PROGRESS.md.
- 0.11.2 — Procreate settings mapping verified against two real brush sets.
- 0.11.1 — Procreate import rework (temp file, loose name matching, zip fallback, picture-less brushes).
- 0.11.0 — Layer masks, curves (Phase 4b done).
- 0.10.0 — PSD open/export.
- 0.9.2 — Procreate and .abr brush import. 0.9.1 — 65 presets, button-per-setting editor. 0.9.0 — brush maker.
Older history: README.md.
