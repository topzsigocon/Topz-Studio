# Known issues / limits
(The full list of kept-on-purpose gaps, with ideas for each, is in docs/REVISIT.md.)
- Nothing has been compiled or run on Android in the authoring environment (no SDK). Report any CI error.
- Procreate built-in shape/grain pictures are not stored in brush files: such brushes keep a round (flat) tip. Size mapping approximate.
- PSD: 8/16-bit RGB/gray only; no CMYK, PSB, adjustment layers; masks baked into alpha on PSD/SVG/PDF export.
- A layer with a mask cannot be merged into; Transform/Adjust blocked on masked layers.
- Brush groups: no multi-select / bulk move yet (one brush at a time). Brush group UI untested on a device.
- Day mode: written without a device run; some small elements may still use fixed colours (CurveView graph, brush preview thumbnails, colour wheel). Report any unreadable text.
- Language: Filipino wording is machine-drafted and not reviewed by a native speaker; dynamic text stays English; some words are intentionally kept in English (technical terms).
- Selections need canvas ≤ 16 MP; blur/sharpen ≤ 10 MP.
- Gestures (0.16.0): with the Fill, Select and Picker tools a two/three-finger tap does nothing (those tools act on the first touch). The first finger paints a brief dab before a hold-to-pick fires; it is rolled back. Timing values (300 ms tap, 500 ms hold) are fixed and untested on a device.
- QuickShape (0.17.0): a long pause in the middle of a slow stroke that happens to look like a line or closed shape will snap it (raise the hold time or turn it off in Settings → Drawing). Triangles and four-corner shapes are snapped as drawn, not regularised. Arcs and open curves are never snapped. After snapping, the shape cannot be dragged to adjust (only constrained with a second finger). Thresholds are tuned on synthetic strokes only.
- Guides (0.18.0): symmetry centre is fixed at the canvas centre; tip pictures are rotated / flipped as angles only (a lopsided tip is not mirrored as a picture); smudge is not mirrored; each copy adds drawing work (kaleidoscope 12 = 24 copies), so very large brushes may feel slow; no snapping to the grid yet and no straight / circle rulers yet (planned 0.18.1). Guide settings are saved in the app, not in the .topz file.
- Rulers (0.18.1): one ruler at a time, its position is not saved with the file; the straight ruler is infinite; the ellipse snap is a radial projection (accurate on the shape, not the exact nearest point); no French curve or perspective ruler and no snap-to-grid yet; lock distance (36 dp) is fixed.
- Fill (0.19.0): Expand grows the region as a square (diagonals reach further than sides); a reference layer is read as its raw pixels (its mask and hidden state are ignored); no gap closing, so a line with a small gap leaks; the reference flag of a layer that is merged away is lost.
