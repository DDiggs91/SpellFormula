# Handover: 2026-12-20

Where the work stands, and what to do next. Read [CLAUDE.md](../CLAUDE.md) first: it describes the code, the commands and the working rule. Never invent Bible rules or "real" physics alone; propose one rule at a time and write down only what the user agreed.

## State

- Branch `octave-tuner-and-leak-balance` holds three commits on top of `main` (chord design tool, octave tuners with leak-balance loudness, six tuner boards), plus the chord-evaluation work described in [effectiveness-guide.md](effectiveness-guide.md). The earlier `several-batteries-and-chords` work is already in `main`. Not pushed.
- `mvn verify` passes.
- These are the user's own files, left uncommitted on purpose: `.devcontainer/devcontainer.json`, `.vscode/` and `server/config/`. `server/config/physics.properties` may still hold the old `search.rangeCents` key; it is ignored, and `search.lowCents`/`search.highCents` take their defaults.
- The UI has not been checked in a browser since the several-batteries work: comparison boards, battery labels, chords grouped by circuit, the grouped example menu, the tuner ring and dropdown, and the wear column.

## What changed in the several-batteries session

- **Several batteries.** `format/BoardSimulator` splits a board into circuits: a battery plus everything joined to it by lines or within the hum's reach. It solves each circuit alone and merges the reports. Batteries in one circuit are refused, because there is no rule for them yet.
- **Comparison boards.** `ui/src/static/examples/compare-*.json` are generated from `engine/src/test/resources/comparisons.json` by `cd ui && npm run gen:comparisons`, and each board shows one comparison. The boards fall into five groups: glyphs on one line, shape of the line, branches, separate paths, and chords. The user found one big board too cluttered, so keep each board to one comparison.
- **The search covers the whole piano** (A0–C8), with frequencies evenly spaced in pitch: 4000 steps, checked against 16000. This changed most earlier pitches.
- **Rule agreed with the user, "no pitch from floating":** a separate path's motion as a whole doesn't count toward its note. Its mean height is taken out before share and hold are computed (`withoutBounce` in `Simulator`). Before this, a floating path's whole-body motion always won and landed on a low octave.
- **Fixed:** a reach test was flipping with coordinate rounding. Also corrected the wave speed description: a line with one end still and one open sounds `wave.speed / L` and odd multiples of it.

## Well-tuned chord boards

All three are in the Chords group. Every glyph on them is wrapped in an octave tuner for its intended octave (written `A4*5@x,y` in `comparisons.json`), and every note is within 0.05 cents. They were re-tuned with tuners by scaling each path's length, using Newton steps on the summed line pushes:

| Board | Notes | Notes |
|---|---|---|
| Well tuned: A and A an octave up | A4, A5 | Closest runner-up 0.31 (A5) |
| Well tuned: A, C, E | A4, C5, E5 | Closest runner-up 0.19 (E5); loudness 0.90, 0.46, 0.83 |
| Well tuned: C, E, G, C | C4, E4, G4, C5 | Closest runner-up 0.08 (C5), down from 0.80 without tuners; E4 is faint (0.011) |

**How they were found.** I tried analytic design first, but it couldn't finish on its own; the method that worked is:

- Give each line the length that rings at its note: 620/L Hz for the battery's line, 1240/L Hz for a separate path.
- Put a path's glyphs near 1/6 and 5/6 of its length. That gives the fundamental three times the hold of any octave. The battery's glyph goes at about 0.55–0.75 of its line.
- Correct the lengths with Newton steps, using the sum of the simulator's line pushes (cents per change in log length) for each piece.
- Build the chord one piece at a time, randomly sampling where each new path sits (gap, side, x offset, glyph sizes), and keep the layouts with the smallest runner-up ratio.

The tool is saved as [tools/ChordDesigner.java](../tools/ChordDesigner.java); its run instructions are at the top of the file.

## Next steps, in suggested order

1. **Octaves: trial of the octave tuner (committed).** At the user's request, a glyph can be wrapped in an optional octave tuner that holds it to one octave, at a reported wear cost (`tuner.wear`). Untuned glyphs still hold every octave equally. Done: the three chord boards use tuners, and six `compare-tuner-*` boards (group "Octave tuners") show it: tuner or not, which octave, a layout it can't fix, one glyph tuned or both, the C–E–G–C chord with and without (tuned has far smaller margins but a faint E4), and a path tuned out of reach (it barely sounds rather than going silent). Open, for later: what the cost should really be (wear isn't modelled; added leak is an option) and the value of `hum.leak`.
2. **Faint separate paths: trial of leak balance (same session).** Loudness is now share × d/(d + `hum.leak`), so most separate paths on the chord boards now land at 0.1–0.9 (median 0.14); the 12 most weakly coupled of 56 stay below 0.01. The user is to judge whether to keep it and what `hum.leak` should be.
3. **A semitone barely matters.** A glyph's hold drops only about 7% one semitone off its note, so a path can pick a neighbour's vibration near the wrong note.
4. **Batteries that affect each other.** These are still refused, since there's no rule yet.
5. **Chord evaluation (built 2026-12-20, see [effectiveness-guide.md](effectiveness-guide.md)).** Formulas carry an optional `intent`, and `Evaluator` grades each circuit against it. The workbench shows the grades in an Effectiveness section of the Results panel (2026-12-21, not yet checked in a browser). Next: let the designer optimise them.
6. **Tooling.** Turn the design method into a repo script, or a "tune this piece" button in the workbench.
7. **Housekeeping.** Push the branch or merge it into `main` (ask first), and check the UI in a browser.
8. **Bigger items from the known gaps:** mana flow, wear, and which chord makes which effect. Also a Bible test file for Law 2.

After any deliberate rule change, re-record `sheet-cases.json` from the Java output. Regenerate the boards, re-check the three tuned boards (their notes will move), and update CLAUDE.md and `docs/provisional-physics.md`.

## Planning guides written this session

Each is a plan with open questions for the user, not agreed rules:

- [formula-generator-guide.md](formula-generator-guide.md): from showing formulas as runes carved into a tablet, to generating formulas from a chord.
- [chord-effects-guide.md](chord-effects-guide.md): the decisions needed for a Bible section on what chords and notes do.
- [effectiveness-guide.md](effectiveness-guide.md): measures for scoring a formula, and an `Evaluator`.
- [3d-guide.md](3d-guide.md): moving to 3D (staves, cubes, spheres, two-sided plates), including the hum through material and closed loops.
