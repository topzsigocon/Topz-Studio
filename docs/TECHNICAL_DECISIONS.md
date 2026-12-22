# Technical decisions
- Groups reuse `Brush.category` (no format change for brushes); empty groups persist in an optional `groups` array in brushes.json — old files still load.
- Built-in category names are reserved so a group can never be confused with a preset category.
- Import: foreign sets (Procreate/.abr) get a group named after the file; Topz files keep their groups.
- Language: runtime dictionary (assets/lang/fil.tsv) instead of strings.xml, because the UI is built in code with English literals; fallback to English keeps every screen usable.
- Workflow: small batches (objective, files, implement, preview, source preview, validate, report); full-repo ZIP per update; no GitHub upload without explicit authorization.
