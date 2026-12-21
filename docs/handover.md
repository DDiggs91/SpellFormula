# Handover: 2026-12-21

Where the work stands, and what to do next. Read [CLAUDE.md](../CLAUDE.md) first: it describes the code, the commands and the working rule. Never invent Bible rules or "real" physics alone; propose one rule at a time and write down only what the user agreed.

## State

- Everything is merged into `main` and pushed, including the 3D view and its finishing work (no lines through objects, two bends at once, placing and dragging in 3D, shared geometry cases). The user has not yet tried placing and dragging in the 3D view in a browser. Ask before pushing, and before merging into `main`.
- `mvn verify` passes.
- `server/formulas/Alpha staff.json` is an untracked formula saved on 2026-12-21 by a server whose working directory was `server/` rather than the repo root. It is the user's: don't commit, move or delete it without asking. (The same mistake once committed a stale `server/config/physics.properties`; it was removed. Run the server from the repo root.)
- The user has looked at the workbench in a browser (flat views, tools, 3D view, waves) and is happy with it. The Effectiveness section of the Results panel has still not been looked at closely.

## Next steps, in suggested order

1. **Octave tuner trial.** The mechanic and its UI are done. Open: what the cost should really be (wear isn't modelled; added leak is an option).
2. **Leak balance trial.** Loudness is share × d/(d + `hum.leak`). Most separate paths on the chord boards land at 0.1–0.9 (median 0.14); the most weakly coupled stay below 0.01. The user is to judge whether to keep it and what `hum.leak` should be.
3. **A loose path can sound an undriven vibration.** Selection is by share × hold and ignores drive, so a separate path sometimes picks a vibration with loudness 0 over a loud one (seen while designing the plate and staff boards). Raise it with the user as a rule question.
4. **A semitone barely matters.** A glyph's hold drops only about 7% one semitone off its note, so a path can pick a neighbour's vibration near the wrong note.
5. **Batteries that affect each other.** Still refused, since there's no rule yet.
6. **Chord grades → designer.** `tools/ChordDesigner.java` optimises the runner-up ratio alone; it could optimise the `Evaluator` measures instead (see [effectiveness-guide.md](effectiveness-guide.md)).
7. **3D, later if needed:** turned objects (the user sees no need now; it would mean a `rotation` in the format and in every surface rule, in both `engine` and `geometry.ts`, with new shared cases), and more 3D comparison boards as questions come up. The 3D view can't place a point in mid-air: set its z in the Selected panel.
8. **Bigger items from the known gaps:** mana flow, wear, and which chord makes which effect ([chord-effects-guide.md](chord-effects-guide.md)). Also a Bible test file for Law 2.

After any deliberate rule change, re-record `sheet-cases.json` from the Java output, regenerate the boards (`cd ui && npm run gen:comparisons`), re-check the three tuned chord boards (their notes will move), and update CLAUDE.md and `docs/provisional-physics.md`.

## How the well-tuned chord boards were found

The three "Well tuned" boards in the Chords group have every glyph in an octave tuner for its intended octave, and every note within 0.05 cents. The method, saved as [tools/ChordDesigner.java](../tools/ChordDesigner.java) (run instructions at the top of the file):

- Give each line the length that rings at its note: 620/L Hz for the battery's line, 1240/L Hz for a separate path.
- Put a path's glyphs near 1/6 and 5/6 of its length (the fundamental then has three times the hold of any octave). The battery's glyph goes at about 0.55–0.75 of its line.
- Correct the lengths with Newton steps on the sum of each piece's line pushes (cents per change in log length).
- Build the chord one piece at a time, randomly sampling where each new path sits, and keep the layouts with the smallest runner-up ratio.

## Planning guides

Each is a plan with open questions for the user, not agreed rules:

- [formula-generator-guide.md](formula-generator-guide.md): original runes and a tablet view, then generating formulas from a chord.
- [chord-effects-guide.md](chord-effects-guide.md): the decisions needed for a Bible section on what chords and notes do.
- [effectiveness-guide.md](effectiveness-guide.md): the measures `Evaluator` grades, and what is next for them.
