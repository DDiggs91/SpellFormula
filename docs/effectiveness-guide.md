# Guide: evaluating how effective a formula is

A plan for grading formulas, so they can be compared and a generator can optimise them. This is not a Bible rule: what counts as "effective" is the user's call. The first part is built (`Evaluator`); the rest waits on rules that don't exist yet.

## Decisions so far (agreed with the user, 2026-12-20)

- **A formula carries its own intent.** The formula JSON has an optional `intent` object: the notes it should sound plus optional targets. On a board with several batteries it applies to each circuit, so a comparison board grades its circuits side by side.
- **Grades are points, not pass/fail.** Each graded measure earns 0 to 1, more the closer it comes. There is no single overall score yet. The measures are shown side by side.
- **In tune is a curve, not a toggle.** A note earns 1 / (1 + (cents off / `eval.halfPointsCents`)²): full points when exact, half at 10 cents (the default), a tenth at 30.
- **Faint notes count as a measure (loudness, balance), not a failure.** `hum.leak` is still undecided, so these numbers will move.
- **Put aside for now:** robustness to carving errors (the jitter test), tolerance from pushes, isolation, and consonance.

## The intent

```json
"intent": {
  "notes": ["C4", "E4", "G4", "C5"],
  "minLoudness": 0.2,
  "maxWidth": 6, "maxHeight": 6,
  "minEfficiency": 1, "minLifetimeHours": 100, "maxBatteryOutput": 2
}
```

- `notes` (required): one per piece. Write a note as `A4`, `C#5`, `Bb3`, or without an octave (`E`), which accepts any octave.
- Every other field is optional. The efficiency, lifetime and battery-output targets are kept and reported as "not modelled" until mana flow and wear exist.

The intended notes are matched to the circuit's sounding pieces using the pairing with the least total cents off. A note with no piece earns 0.

## Measures

| Measure | Status | Value | Points |
|---|---|---|---|
| **Accuracy** | Graded | Total cents off over the notes that sound | Mean of each note's points (curve above); a missing note earns 0 |
| **Loudness** | Graded | Faintest intended note | Mean of loudness ÷ target, up to 1. The target is `minLoudness`, else `eval.loudnessTarget` (0.1) |
| **Balance** | Graded | Faintest intended note ÷ loudest | The same ratio |
| **Margin** | Graded | Worst runner-up ratio (runner-up strength ÷ chosen) | Mean of 1 − ratio; a missing note earns 0 |
| **Unwanted notes** | Graded | Pieces that sound but match no intended note | Share of the circuit's loudness that is in intended notes |
| **Width, height, depth** | Graded if `maxWidth`/`maxHeight`/`maxDepth` set, else reported; depth is listed only for a circuit off the flat sheet or with `maxDepth` | Bounding box | Target ÷ value, up to 1 |
| **Line length** | Reported | Total line length | |
| **Glyphs** | Reported | Total glyph size, with count and tuners | |
| **Glyph wear** | Reported | Sum of each glyph's wear factor (tuner = `tuner.wear`) | Wear itself isn't modelled |
| **Efficiency** | Not modelled | | Needs mana flow and effects |
| **Lifetime** (usage-hours before breaking) | Not modelled | | Needs wear (Law 4) |
| **Battery output** (mana per second required) | Not modelled | | Needs mana flow |

Added beyond the first list (total cents off, loudness, efficiency, usage-hours, battery output): **margin** (how close a small change is to flipping a note), **balance**, **unwanted notes**, **size** (width, height, line length) and **glyph cost** (size, count, tuners, wear factor).

## Where it is in the code

- **Schema:** `intent` and `noteName` in `schema/formula.schema.json`. The UI keeps the intent when editing a formula.
- **Engine:** `format/Evaluator` returns an `Evaluation` per circuit: each note's match (piece, note sounded, cents off, loudness, points) and every measure (status, value, target, points, detail). The grading settings `eval.halfPointsCents` and `eval.loudnessTarget` are in `config/physics.properties`, marked "grading, not physics".
- **Boards:** 13 comparison boards carry an intent, set in `engine/src/test/resources/comparisons.json` (`"intent": {...}` on a comparison) and copied to the board by `npm run gen:comparisons`.
- **Server:** `POST /api/simulate` (and each saved formula's report) adds `evaluation` beside the report's fields; it is null when the formula has no intent.
- **Workbench:** an Effectiveness section at the top of the Results panel: the intent, each circuit's notes (intended → sounded, cents off; a missing note in red), and a table of measures with a points bar (green from 0.8, orange from 0.4, red below), the value and the target. Hover a row for its detail. Not-modelled measures are listed in one line underneath. The intent is edited in the Formula JSON box; the user doesn't want a form for it.
- **Table:** `tools/Evaluate.java` prints the grades for any formula files. Run instructions are at the top of the file.
- **Tests:** `EvaluatorTest` covers note names, the schema, the points curve, the well-tuned chords, tuners trading balance for margin, the wrong octave, an unwanted path, a missing note, and targets.

## Baseline (default settings)

| Board / circuit | Accuracy | Loudness | Balance | Margin | Unwanted |
|---|---|---|---|---|---|
| Tuned A4–A5 | 1.00 | 1.00 | 0.81 | 0.85 | 1.00 |
| Tuned A4–C5–E5 | 1.00 | 1.00 | 0.52 | 0.93 | 1.00 |
| Tuned C4–E4–G4–C5 | 1.00 | 0.78 | 0.01 | 0.98 | 1.00 |
| Same chord, no tuners | 1.00 | 1.00 | 0.26 | 0.36 | 1.00 |
| A C♯ E, as-is | 0.82 | 1.00 | 0.14 | 0.16 | 1.00 |
| A C♯ E, E further away | 0.64 | 0.47 | 0.00 | 0.06 | 1.00 |
| A C♯, gap 2 | 0.01 | 1.00 | 0.92 | 0.09 | 1.00 |
| A E, passed through a C♯ path | 0.02 | 1.00 | 0.43 | 0.14 | 0.69 |

## Next steps

1. **Check the Effectiveness section in a browser** (built 2026-12-21, not yet looked at).
2. **Feed it to the designer:** `tools/ChordDesigner.java` optimises the runner-up ratio alone; it could optimise these measures instead.
3. **Decide whether to combine the measures** into one score (weights in the intent?) once the measures settle.
4. **Later, as rules arrive:** effect strength (chord effects), lifetime and wear, battery output and efficiency (mana flow). Robustness, tolerance, isolation and consonance can come back on request.
