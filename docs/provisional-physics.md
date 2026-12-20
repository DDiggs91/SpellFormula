# Provisional physics

These are **placeholder rules** for the formula workbench, so it can compute something while the real rules are worked out. They are not part of the Bible. Every number they use is a setting in `config/physics.properties`, which can also be edited in the workbench's Settings tab.

The code is in `src/main/java/com/example/spellformula/engine/Simulator.java`.

## Shape

A formula is one battery feeding a single chain of glyphs: battery → glyph 1 → glyph 2 → …. Lines join neighbours in the chain, and a line's length is the straight-line distance between its ends. Branching is not supported yet.

## Flow

- Each glyph draws `glyph.drawPerSize × size` mana per second to do its work.
- Each line loses a fraction `1 − exp(−length / line.lossLength)` of the mana entering it, which returns to raw.
- The chain's demand is what the battery must supply so that every glyph gets its full draw. The battery supplies the smaller of that demand and its output rate.
- Mana is sent down the chain. Earlier glyphs are served first, so a weak battery starves the glyphs at the end.
- Glyph work, line loss and anything left at the end of the chain all return to raw. The conservation check confirms that they add up to what the battery supplied (Law 1).

## Hum and resonance

The hum is a property of the whole system. No glyph or battery seeds it.

- **Local hum.** Each glyph has one, and the system settles into the state of least tension.
- **Tension** has three sources:
  - a glyph pulling its local hum toward the nearest octave of its note, weighted by its *pull*: `glyph.pull × loudness × mana reaching it`;
  - a line pulling the hums at its two ends together, with strength `line.stiffness × exp(−length / line.reach)`;
  - unconnected glyphs within `neighbour.reach` pulling each other's hums together, with strength `neighbour.stiffness`, falling linearly to 0 at the reach.
- **Tension measure.** Each pull costs its strength × (difference in cents)².
- **Loudness.** `size × (1 + reinforce.strength × Σ nearby glyphs of the same note)`. Each nearby glyph counts 1 at zero distance, falling to 0 at `neighbour.reach`.
- **Finding the settled state.** The simulator tries every candidate pitch across an octave in steps of `search.stepCents`. For each candidate, every glyph aims for the octave of its note nearest the candidate. The hums are then solved for least tension, and the octaves re-checked until they stop changing. The lowest-tension result wins, so no starting value is involved.
- **Resonance.** The pull-weighted mean of the settled hums. The physics is the same in every octave, so the resonance is reported in the octave from C4 up to C5.
- **Tension (reported).** The square root of the leftover tension ÷ total pull, in cents.
- **Push (workbench arrows).** How much a glyph or line moves the resonance: the change in resonance, in cents, per unit change in the log of its strength (its pull, or a line's stiffness), with each glyph's octave held fixed. It is worked out by nudging the strength 1% each way and re-solving. Read it as "cents the resonance would move if this got twice as strong", as a straight-line estimate. A glyph pushes from the resonance toward its own note. Under the current rules the glyph pushes always add up to zero, and every line's push is zero (see the known issue below).

## Wear and lifetimes

- **Dissonance** of a glyph is the interval between its note and its own settled hum, scored with the `dissonance.0` to `dissonance.11` table and interpolated between semitones. Even a small detune scores some dissonance.
- **Wear rate** is `mana reaching the glyph × wear.perMana × (1 + wear.forcing × dissonance)`.
- **Glyph life** is `glyph.integrityPerSize × size ÷ wear rate`. The pattern lasts as long as its first glyph to wear out.
- **Battery life** is `capacity ÷ (supply + leak)`, where leak is `leakRate × capacity`. This ignores the charge falling over time.

## Not modelled yet

- Induction across gaps
- Which chord makes which effect
- Correction patterns
- Branching
- Change over time (everything is a steady state)

## Known issue

Under these rules, the resonance always equals the pull-weighted average of the glyphs' target notes: the line and neighbour pulls cancel out of the average. They change how strained each glyph is, but not the resonance itself. Order and spacing still change the resonance, but only by changing how much mana reaches each glyph.
