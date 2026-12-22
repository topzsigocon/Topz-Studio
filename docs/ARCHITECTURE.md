# Architecture
- `:core` (pure Kotlin/Android-free where possible): drawing (brushes, BrushLibrary, BrushGroups, TipStore, Grain, StrokeRenderer, adjustments, curves, PaintDocument, masks), document formats (`.topz`, PSD, brush formats), vector model.
- `:app`: workspace UI (WorkspaceActivity, PaintView, CurveView), the Vec.Draw vector editor screen, signing/CI config.
- Brush library file `brushes.json` ("topzbrushes" v1): brushes (+ optional `groups` list). Brush groups are the `category` string of custom brushes; built-in categories are reserved names.
- Detail on vectors: VECTOR_ENGINE.md.
