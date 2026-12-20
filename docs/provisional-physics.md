# Provisional physics

These are **placeholder rules** for the formula workbench, so it can compute something while the real rules are worked out. They are not part of the Bible. Every number they use is a setting in `config/physics.properties`, which can also be edited in the workbench's Settings tab.

The code is in `engine/src/main/java/com/example/spellformula/engine/Simulator.java`. It is a port of the prototype `experiments/sheet.py` and reproduces its results; the test `SimulatorTest` checks this against `engine/src/test/resources/sheet-cases.json`, which holds `sheet.py`'s output for its `CASES`, each converted to the JSON formula format.

## Shape

- A formula is a battery, points and straight lines between them. A point is a glyph, a joint (a junction, a bend, or the free start of a separate path) or an output.
- The battery feeds one line. A point may have at most 4 lines: a split has at most 3 branches.
- A point with one line is an open end: a dead end if it is a glyph, an output if it is an output.
- Lines may meet only at a shared point. Lines that cross, or come closer than `link.touch` anywhere else, are refused.
- **Pieces.** A connected set of lines is a piece. Piece 0 is the battery's; the others are separate paths, with no battery of their own.
- Formulas are JSON documents in the format of `schema/formula.schema.json`. Positions are 3D, but for now every z must be 0, and there must be exactly one battery.

## The vibration

- **Lines carry a wave** that runs at `wave.speed`. On its own, a line of length L with one end still and the other open sounds `wave.speed / (4 L)`.
- **Ends.** The battery's end is held still. Outputs, dead ends and the free ends of separate paths are open. At a point where lines meet, the wave has the same height on every line, and what flows in flows out.
- **Glyphs** are points on the wave that draw it toward their note. A glyph adds `glyph.strength × size × k² × sin(2π × detune)` to the balance at its point, where detune is how far the pitch is from the nearest octave of the glyph's note, as a fraction of an octave (−½ to ½). Above its note it acts like a weight and below like a spring, so vibrations are drawn toward the note. The tritone is where it pushes away.
- **The hum's link across gaps.** Any two sample points within `link.reach` of each other are joined like a spring, with strength `link.strength × (1/d^link.fade − 1/link.reach^link.fade)`. The only exception is two points on the same piece that are already closer than `link.reach` along the lines. The link also stiffens the lines it joins, so a nearby line changes a formula even when it barely moves. This is kept on purpose: layout matters.
- **One solve.** The whole sheet is one set of equations, and lines are sampled every `sample.spacing` to place the links. A frequency is a vibration (mode) of the formula when the equations have a solution there. One scan over the `search.rangeCents` either side of A4, in `search.steps` steps, plus bisection, finds every mode. There is no back-and-forth.

## What each piece sounds

- Each piece sounds one vibration, so separate paths can sound different notes. That is how one battery makes a chord.
- **Drive.** How hard the battery pumps a mode: (its slope at the battery ÷ k)² ÷ its total energy. A mode with less than `drive.undriven` of the best drive can power nothing.
- **Strength** of a mode for a piece is share × hold:
  - share is the fraction of the mode's energy in this piece;
  - hold is the sum, over the piece's glyphs, of `size × influence × (1 + cos(2π × detune)) / 2`, where influence is the glyph's height², with the piece's highest point = 1. A piece with no glyphs has hold 1.
- Among the modes the battery drives, the piece sounds the one with the highest strength. A piece that no driven mode reaches is silent.
- **Loudness** is drive × share for the chosen mode: how much the battery pumps into the piece.
- **Candidates.** The workbench lists each piece's `report.candidates` strongest modes. When the runner-up comes within 10% of the best, it notes a close call: a small change could flip the piece to the other pitch.

## Workbench readouts

- **Detune (orange arrow)** of a glyph is its piece's pitch minus the nearest octave of the glyph's note.
- **Push (blue arrows)** is how far a glyph or line moves its piece's pitch, in cents per unit change in the log of its size (glyph) or length (line). Read it as "cents the pitch would move if this got twice as big", as a straight-line estimate. It is a first-order result from the chosen mode's shape, with everything else held in place, and it follows that mode even if a bigger change would flip the piece to another one.
- **Wave.** Each line's height in the chosen mode of its piece, drawn across the line.

## Not modelled yet

- Mana flow, wear and lifetimes. The earlier chain-only rules were removed with branching, since there is no agreed rule for how mana splits at a junction.
- Which chord makes which effect
- Correction patterns
- Change over time (everything is a steady state)
- 3D positions
