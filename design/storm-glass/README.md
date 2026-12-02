# LIGH7NING Storm Glass — vector asset kit v1.0

Original vector redraws inspired by the provided design references. Not pixel-identical extractions. SVG artwork is editable and transparent outside the shapes. The reference images are included for visual comparison only; never use full mockup images as interactive UI.

## Codex integration
- Preserve the existing VPN core and stable branch. Inspect existing project paths before importing.
- `branding/`: gold, white and black 7/bolt mark; standalone gold crown; circular and rounded-square premium buttons, default and active.
- `icons/`: 30 white outline icons, 24×24 viewBox, 1.75 stroke; five-bar ping indicators in four colors, levels 0–5. Use real latency data and neutral level 0 when unknown.
- `components/`: reusable material references for search, pills, server rows and cards in default/selected states. Implement their geometry and gradients using Compose, not stretched bitmaps. Labels and inputs must remain live.
- `flags/`: transparent 128×128 glass overlay in two states. `build_flags.py` downloads the 27 source SVGs from Circle Flags and produces 54 composite SVGs, keeping the underlying artwork proportional. The source flags are NOT included; the script was not run because network access was unavailable. Review upstream license, pin a source revision, retain required notices and visually verify every flag before integrating. Do not fetch flags at runtime. Country code SG = Singapore.
- `references/`: visual authority for composition and materials; numeric server counts, city names and ping values are illustrative only.
- `preview/`: contact sheet of the generated vector artwork.

## Design tokens
Background #03080D / #071119; glass #101D27; border #506674; gold #FFB800; cyan #00D9FF; green #36E66D; text #F5F8FC; muted #A6B4BF.
Use Inter (or Vazirmatn for Persian) from official upstream, with license files. No fonts bundled.
Use 48dp minimum interactive targets; keep graphics square with ContentScale.Fit; avoid FillBounds. For dynamic pills/cards recreate radii, strokes and gradients in Compose. Android VectorDrawable does not support arbitrary SVG constructs; import simple icons as vectors or render SVG using a supported library, or generate density-appropriate transparent PNG/WebP assets offline. Never silently flatten gradients or distort shapes. Verify visual parity on emulator/device. No code or VPN changes included.

## Provenance
SVG drawings are original redraws produced for this project, not copied Lucide or Tabler paths. No third-party icon library is bundled. Circle Flags source is external and requires separate review: https://github.com/HatScripts/circle-flags . References are the user-provided/generated mockups. Verify brand mark approval before public release.
