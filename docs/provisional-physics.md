# Provisional physics

These are **placeholder rules** for the formula workbench, so it can compute something while the real rules are worked out. They are not part of the Bible. Every number they use is a setting in `config/physics.properties`, which can also be edited in the workbench's Settings tab.

The code is in `engine/src/main/java/com/example/spellformula/engine/Simulator.java`. The test `SimulatorTest` checks it against the reference results in `engine/src/test/resources/sheet-cases.json`, first recorded from the original prototype and re-recorded when the search was widened to the whole piano, again when separate paths stopped sounding their motion as a whole, and (loudness only) for leak balance; each case is a formula in the JSON format.

## Shape

- A formula is a battery, points and straight lines between them. A point is a glyph, a joint (a junction, a bend, or the free start of a separate path) or an output.
- The battery feeds one line. A point may have at most 4 lines: a split has at most 3 branches.
- A point with one line is an open end: a dead end if it is a glyph, an output if it is an output.
- Lines may meet only at a shared point. Lines that cross, or come closer than `link.touch` anywhere else, are refused. In 3D a line may pass over another, as long as it clears `link.touch`.
- **Pieces.** A connected set of lines is a piece. Piece 0 is the battery's; the others are separate paths, with no battery of their own. With several batteries, pieces are numbered circuit by circuit.
- **A separate path needs a glyph.** With no battery, only glyphs can give it a pitch, so a separate path with lines but no glyph is refused. A point on no line is left alone: it cannot vibrate. (Agreed with the user, 2026-12-21.)
- **Loops are ordinary lines** (agreed with the user, 2026-12-21). Lines may close into a ring, anywhere in a formula. The wave simply runs round it, so a ring's pitch comes from its perimeter and its glyphs pin where its still points fall. No special rule: closing a battery line into a ring leaves the formula with no open end, which raises its pitch a lot (about 100 Hz to 900 Hz for the `Ring or open line` board), and a ring inside a battery line acts like two branches side by side. The `Loops` boards compare them.
- Formulas are JSON documents in the format of `schema/formula.schema.json`, with at least one battery.
- **Space.** A formula lives in free 3D space; z = 0 is the flat sheet. Every gap and reach is a straight 3D distance, so the hum reaches straight through whatever an object is made of, at full strength (agreed with the user, 2026-12-21: the material doesn't matter, and an object's shape means nothing in itself). A turned or moved formula sounds exactly the same.
- **Objects and curved lines** (agreed with the user, 2026-12-21). A formula may list objects (box, sphere, cylinder) and points may sit on them. A line between two points on the same curved surface follows it the shortest way: a great-circle arc on a sphere, a helix round a cylinder (straight on the unrolled side). Every other line is straight. **A curved line vibrates exactly like a straight line of the same length**: its length is measured along the surface, and its sample points lie on the curve, so only where it lies changes the hum. **A line runs on a surface or through the air, never through an object** (agreed with the user, 2026-12-21, so there are no holes through a plate): a line between two faces of one object needs a joint on each edge it crosses, a line from anywhere else may touch an object's surface but not enter it, and a point not on an object may not be inside one. Opposite points need a point between them. Objects stay square to the axes (a staff lies along x, y or z); the user sees no need to turn them for now. A joint with two lines is invisible to the wave, so bends cost nothing.
- **Several batteries.** A board may hold several batteries only if they cannot affect each other. Each battery, with everything joined to it by lines or by the hum (lines closer than `link.reach`, directly or through other lines), is a circuit, and each circuit is solved as if it were alone. Batteries that share a circuit are refused, because there is no rule for them yet. A path out of reach of every battery is silent.

## The vibration

- **Lines carry a wave** that runs at `wave.speed`. On its own, a line of length L with one end still and the other open sounds `wave.speed / L`, and odd multiples of that.
- **Ends.** The battery's end is held still. Outputs, dead ends and the free ends of separate paths are open. At a point where lines meet, the wave has the same height on every line, and what flows in flows out.
- **Glyphs** are points on the wave that draw it toward their note. A glyph adds `glyph.strength × size × k² × sin(2π × detune)` to the balance at its point, where detune is how far the pitch is from the nearest octave of the glyph's note, as a fraction of an octave (−½ to ½). Above its note it acts like a weight and below like a spring, so vibrations are drawn toward the note. The tritone is where it pushes away.
- **Octave tuners.** A glyph may be wrapped in an octave tuner (`"tuner": {"octave": 4}` on the glyph node; 4 means C4 to B4). Detune is then measured from the glyph's note in that octave only. Outside that octave (more than a tritone from that note) the glyph neither draws nor holds, so a piece whose glyphs are all tuned can sound only in their octave. The draw is zero at the tritone either way, so the balance stays continuous. The cost is wear: a tuned glyph reports `tuner.wear` (default 1.5) against 1 for a plain glyph. Wear is not modelled yet, so this is only reported. (Asked for by the user as a provisional mechanic. Glyph patterns are not laws, so it is not a Bible rule.)
- **The hum's link across gaps.** Any two sample points within `link.reach` of each other are joined like a spring, with strength `link.strength × (1/d^link.fade − 1/link.reach^link.fade)`. The only exception is two points on the same piece that are already closer than `link.reach` along the lines. The link also stiffens the lines it joins, so a nearby line changes a formula even when it barely moves. This is kept on purpose: layout matters.
- **One solve.** The whole sheet is one set of equations, and lines are sampled every `sample.spacing` to place the links. A frequency is a vibration (mode) of the formula when the equations have a solution there. One scan from `search.lowCents` to `search.highCents` (by default the whole piano, A0 to C8), in `search.steps` steps evenly spaced in pitch, plus bisection, finds every mode. There is no back-and-forth.

## What each piece sounds

- Each piece sounds one vibration, so separate paths can sound different notes. That is how one battery makes a chord.
- **No pitch from floating.** A separate path is open at both ends, so it can also move as a whole. That motion gives it no pitch: for a separate path, its mean height along its length is taken out before share and hold are worked out, so only the rest of its motion counts. The battery's piece is held at the battery and is left as it is. (Without this, a path moving as a whole held every glyph fully and always won, landing on a low octave of its glyphs' note. Agreed with the user.)
- **Drive.** How hard the battery pumps a mode: (its slope at the battery ÷ k)² ÷ its total energy. A mode with less than `drive.undriven` of the best drive can power nothing.
- **Strength** of a mode for a piece is share × hold:
  - share is the fraction of the mode's energy in this piece;
  - hold is the sum, over the piece's glyphs, of `size × influence × (1 + cos(2π × detune)) / 2`, where influence is the glyph's height², with the piece's highest point = 1. A tuned glyph adds nothing outside its octave. A piece with no glyphs has hold 1.
- Among the modes the battery drives, the piece sounds the one with the highest strength. A piece that no driven mode reaches is silent, and so is a separate path the hum cannot reach from the battery's piece, directly or through other paths (checked from the links themselves, so rounding in the drive cannot power it).
- **Loudness (leak balance).** Hum leaks back to raw mana (Law 3), so each mode settles where what the battery pumps in equals what leaks out. With d the mode's drive divided by the best-driven mode's, loudness is `share × d / (d + hum.leak)`. A weakly coupled separate path takes longer to build up but is not crushed: with `hum.leak` = 0.001, across the 56 separate paths on the chord boards the median loudness went from about 1/3000 of the battery line's to 0.14, and 35 are at 0.1 or more. The most weakly coupled paths stay faint (12 are below 0.01), and a far path is still fainter than a near one. `hum.leak` = 0 makes loudness share alone. (Before this, loudness was drive × share.) The reported drive is relative to the best-driven mode.
- **Candidates.** The workbench lists each piece's `report.candidates` strongest modes. When the runner-up comes within 10% of the best, it notes a close call: a small change could flip the piece to the other pitch.

## Workbench readouts

- **Detune (orange arrow)** of a glyph is its piece's pitch minus the nearest octave of the glyph's note.
- **Push (blue arrows)** is how far a glyph or line moves its piece's pitch, in cents per unit change in the log of its size (glyph) or length (line). Read it as "cents the pitch would move if this got twice as big", as a straight-line estimate. It is a first-order result from the chosen mode's shape, with everything else held in place, and it follows that mode even if a bigger change would flip the piece to another one.
- **Wave.** Each line's height in the chosen mode of its piece, drawn across the line.

## Grading (not physics)

`format/Evaluator` grades a formula against the `intent` in its JSON. Its two settings, `eval.halfPointsCents` and `eval.loudnessTarget`, live in `config/physics.properties` beside the physics but don't change the simulation. See [effectiveness-guide.md](effectiveness-guide.md).

## Not modelled yet

- Mana flow, wear and lifetimes. The earlier chain-only rules were removed with branching, since there is no agreed rule for how mana splits at a junction.
- Which chord makes which effect
- Correction patterns
- Change over time (everything is a steady state)
- Batteries that affect each other
