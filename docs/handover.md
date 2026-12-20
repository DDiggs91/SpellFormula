# Handover: 2026-12-20

Where the work stands, and what to do next. Read [CLAUDE.md](../CLAUDE.md) first: it describes the code, the commands and the working rule. Never invent Bible rules or "real" physics alone; propose one rule at a time and write down only what the user agreed.

## State

- Branch `several-batteries-and-chords` holds two commits on top of `main`. It is not pushed and not merged.
  - `0114096`: boards with several batteries, the piano-wide search, the no-pitch-from-floating rule, a rounding fix, and re-recorded reference cases.
  - `271ceef`: 53 comparison boards and their generator.
- `mvn verify` passes.
- These are the user's own files, left uncommitted on purpose: `.devcontainer/devcontainer.json`, `.vscode/` and `server/config/`. `server/config/physics.properties` still holds the old `search.rangeCents` key. It is ignored now, and `search.lowCents`/`search.highCents` take their defaults.
- The UI has not been checked in a browser this session. That covers the comparison boards, the battery labels on multi-battery boards, chords grouped by circuit, and the grouped example menu.

## What changed this session

- **Several batteries.** `format/BoardSimulator` splits a board into circuits: a battery plus everything joined to it by lines or within the hum's reach. It solves each circuit alone and merges the reports. Batteries in one circuit are refused, because there is no rule for them yet.
- **Comparison boards.** `ui/src/static/examples/compare-*.json` are generated from `engine/src/test/resources/comparisons.json` by `cd ui && npm run gen:comparisons`, and each board shows one comparison. The boards fall into five groups: glyphs on one line, shape of the line, branches, separate paths, and chords. The user found one big board too cluttered, so keep each board to one comparison.
- **The search covers the whole piano** (A0–C8), with frequencies evenly spaced in pitch: 4000 steps, checked against 16000. This changed most earlier pitches.
- **Rule agreed with the user, "no pitch from floating":** a separate path's motion as a whole doesn't count toward its note. Its mean height is taken out before share and hold are computed (`withoutBounce` in `Simulator`). Before this, a floating path's whole-body motion always won and landed on a low octave.
- **Fixed:** a reach test was flipping with coordinate rounding. Also corrected the wave speed description: a line with one end still and one open sounds `wave.speed / L` and odd multiples of it.

## Well-tuned chord boards

All three are in the Chords group, and every note is within 0.05 cents:

| Board | Notes | Notes |
|---|---|---|
| Well tuned: A and A an octave up | A4, A5 | |
| Well tuned: A, C, E | A4, C5, E5 | Separate paths about 1/40 to 1/500 as loud as A |
| Well tuned: C, E, G, C | C4, E4, G4, C5 | Narrowest margin: G4's runner-up at 0.80 of its strength |

**How they were found.** I tried analytic design first, but it couldn't finish on its own; the method that worked is:

- Give each line the length that rings at its note: 620/L Hz for the battery's line, 1240/L Hz for a separate path.
- Put a path's glyphs near 1/6 and 5/6 of its length. That gives the fundamental three times the hold of any octave. The battery's glyph goes at about 0.55–0.75 of its line.
- Correct the lengths with Newton steps, using the sum of the simulator's line pushes (cents per change in log length) for each piece.
- Build the chord one piece at a time, randomly sampling where each new path sits (gap, side, x offset, glyph sizes), and keep the layouts with the smallest runner-up ratio.

The scratch tool, `D4.java`, is in the session scratchpad and may be gone. The method above is enough to rebuild it.

## Next steps, in suggested order

1. **Rule to decide next: octaves.** A glyph holds every octave of its note equally, and its pull grows with pitch (the k² term). So pieces often land on the right note in a high octave, such as E7 instead of E4. This is now the main thing making chords hard. Options include making glyphs favour lower vibrations, or penalising distance from the glyph's own octave. Ask the user; don't choose.
2. **Faint separate paths.** Induced notes are 1/200 to 1/2000 as loud as the battery line. Is that intended?
3. **A semitone barely matters.** A glyph's hold drops only about 7% one semitone off its note, so a path can pick a neighbour's vibration near the wrong note.
4. **Batteries that affect each other.** These are still refused, since there's no rule yet.
5. **Tooling.** Turn the design method into a repo script, or a "tune this piece" button in the workbench.
6. **Housekeeping.** Push the branch or merge it into `main` (ask first), and check the UI in a browser.
7. **Bigger items from the known gaps:** mana flow, wear, and which chord makes which effect. Also a Bible test file for Law 2.

After any deliberate rule change, re-record `sheet-cases.json` from the Java output. Regenerate the boards, re-check the three tuned boards (their notes will move), and update CLAUDE.md and `docs/provisional-physics.md`.

## Planning guides written this session

Each is a plan with open questions for the user, not agreed rules:

- [formula-generator-guide.md](formula-generator-guide.md): from showing formulas as runes carved into a tablet, to generating formulas from a chord.
- [chord-effects-guide.md](chord-effects-guide.md): the decisions needed for a Bible section on what chords and notes do.
- [effectiveness-guide.md](effectiveness-guide.md): measures for scoring a formula, and an `Evaluator`.
- [3d-guide.md](3d-guide.md): moving to 3D (staves, cubes, spheres, two-sided plates), including the hum through material and closed loops.
