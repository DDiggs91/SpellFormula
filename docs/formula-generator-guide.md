# Guide: from formula JSON to a formula generator

A plan for turning the formula JSON files into something that looks and works like a magic-system tool. Each step is useful on its own. Step 1 changes only how formulas look; none of these steps change the physics.

**Already there (2026-12-21):** the workbench's 3D view carries the carved look. Lines are inlaid in carved channels on stone objects, glyphs are discs carved with their symbol and coloured by how far off their note they are, each piece has its own colour, and the waves move. What follows is what is still open.

## Step 1: show a formula as runes carved into a tablet

Goal: read any formula JSON, including the multi-battery comparison boards, and draw it as a stone tablet with carved runes. Show it next to the working sheet, not instead of it.

**Where it goes**
- New UI module `ui/src/ts/tablet/`, with `layout.ts` (formula → tablet coordinates) and `draw.ts` (SVG). Build the SVG with `s()` from `dom.ts`, never HTML strings, and keep styles in `ui/src/css/tablet.css`, as CLAUDE.md requires.
- Add a "Tablet" view toggle that listens to the `formula` event, so it redraws whenever the formula changes.
- Allow export as SVG, and later PNG through a canvas, so formulas can be shared as images.

**Layout**
- Fit the formula's bounding box into a tablet shape: a rounded rectangle or a slab with chipped corners, with a margin. Keep the aspect ratio, and turn a very wide formula sideways.
- Several circuits mean several tablets, or one tablet with a carved dividing line.

**What each formula part becomes**

| Formula part | On the tablet |
|---|---|
| Line | A carved groove: a dark stroke with a lighter offset edge, so it looks cut into the stone |
| Glyph | A rune, scaled by `size` |
| Battery | A round socket or set gem: the source |
| Output | A notch or open mark at the tablet's edge side |
| Joint | A small drilled dot |

The 12 runes, one per note (α–χ), need **original designs**. Nothing may come from *Mother of Learning*. A simple, consistent way to make them: each rune is a stroke figure on a small grid, where the note's place in the octave sets the stroke count or angle, so related notes look related. The user should approve the designs; they're aesthetic, not Bible rules, but they become the system's identity.

**Stone look, all SVG and all in CSS or SVG defs**
- Texture: `feTurbulence` plus `feDiffuseLighting` give grainy stone, with a subtle vignette at the edges.
- Carved look: draw each groove twice, a dark inner stroke and a light stroke offset by 1px toward the light source. Alternatively, use an `feMorphology` plus `feOffset` emboss filter on the rune layer.
- Wear (optional): random chips along the tablet edge, made from a seed derived from the formula name, so the same formula always looks the same.

**Done when** every example in `ui/src/static/examples/` draws without overlap or clipping, and the tablet is legible at the panel's size.

## Step 2: let the tablet show the simulation

Piece colours, detune colours and moving waves already exist (sheet and 3D view). Still open: grooves that glow brighter where the wave moves more, with brightness following loudness. With leak balance most separate paths sit at 0.1–0.9 (median 0.14), but the most weakly coupled are below 0.01, so a log scale may be needed.

## Step 3: generate formulas from an intent

Input: a chord, such as "C4 E4 G4 C5". Output: a formula JSON that sounds it, drawn as a tablet.
- Port the design method from [handover.md](handover.md) into engine code, `format/Designer` or similar:
  - choose lengths from the physics (620/L for the battery's line, 1240/L for a path);
  - put glyphs near 1/6 and 5/6 of each path;
  - correct lengths with Newton steps on the line pushes;
  - add one path at a time, sampling placements and keeping the layouts with the smallest runner-up ratio.
- Expose it as `POST /api/design` with `{notes: [...], seed?}` returning `{formula, report}`. Show progress, because a four-note chord took about 5 minutes. Speed-ups: fewer candidates per stage, or a cache of designed single paths.
- Report honestly when no design is found, and show the closest attempt.
- Octave tuners on every glyph (as on the well-tuned boards) make this easier and faster.

## Step 4: make it a tool

- Lock pieces you like and regenerate the rest.
- Show several variants from different seeds, side by side as tablets.
- Save designed formulas to `formulas/` with the notes they were designed for.
- Once the chord-to-effect mapping exists in the Bible, use effects as the input: "I want X" leads to the chord, then the formula, then the tablet.

## Questions for the user before starting

1. What should the runes look like: angular carved strokes, flowing curves, or something else? Should related notes look related?
2. What material and mood: grey stone, dark slate, clay, metal plates?
3. Is the 3D view now the tablet, or is a flat stone tablet (Step 1) still wanted beside the sheet?
4. For Step 3, which matters more: the closest tuning, or a margin against a small change flipping a note?
