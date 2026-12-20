# Guide: deciding what chords and notes do

This is a plan for adding the chord-to-effect mapping to the Bible. It is **not** Bible content. Every choice below is an open question for the user; per CLAUDE.md, rules are proposed one at a time and written down only once agreed.

## What the Bible already says

- [02-resonance.md](../bible/02-resonance.md): chords of glyphs produce effects. A formula settles into one whole-formula resonance, and tuning happens only through glyphs.
- [01-laws.md](../bible/01-laws.md):
  - Effects return processed mana to raw (Law 1), so every effect has a mana cost and a release.
  - Glyphs are established patterns, not laws.
  - Wear (Law 4) is a cost of flowing mana.
- The simulator already reports, for each piece: its note, how far off it is in cents, its loudness, and a runner-up margin.

Whatever the mapping is, it can only read things like these.

## Decisions, in a suggested order

Each one is a single question to put to the user.

1. **What is an "effect" in this world?** Is it a physical change (heat, force, light), an abstract one (binding, warding, sensing), or both? This sets the vocabulary for everything else.
2. **Do single notes do anything?** Options:
   - a single note has a basic "element" or quality;
   - a single note does nothing, and only intervals or chords act;
   - a single note only shapes a chord's effect.
3. **What decides the effect?**
   - The set of pitch classes, so C–E–G is one chord in any octave and any order.
   - The intervals, so every major chord is related.
   - Exact notes and octaves.

   Interval-based rules give a world a learnable grammar. Exact-note rules make it more like a lookup table.
4. **What do the other properties do?** For each property, choose whether it matters and how:

   | Property | Possible meaning |
   |---|---|
   | Octave | Scale or range: lower is bigger or slower |
   | Loudness | Strength of the effect, and its mana cost |
   | Detune in cents | Instability or side effects, tying into wear and Bible law 4 ("forcing a mismatched resonance causes extra wear") |
   | Runner-up margin | Reliability: a near-tie might flicker between two effects |
   | Battery's note versus separate paths' notes | Root versus modifiers? |

5. **Consonance and dissonance.** The Bible already says induction across gaps follows consonance. Do consonant chords make stable effects and dissonant ones volatile or destructive? Is dissonance useful, or only dangerous?
6. **Where does the effect happen?** At outputs only, which the formula already has, or across the whole formula? Does each output carry the effect of its own piece?
7. **Cost and duration.** How do mana drawn and returned to raw (Law 1) scale with the effect? Does an effect last while mana flows, or is it a one-off release?
8. **How many chords are named?** Options:
   - a small fixed set of known chord-patterns, like spells;
   - a combinational grammar where any chord means something;
   - a mix, with named stable chords and unpredictable others.

   This decides how "discovered" magic feels in the setting.

## How each agreed rule turns into work

- **Bible:** a new file, such as `bible/03-effects.md`, written one agreed rule at a time, in the style of the existing files. Undecided values stay as capital-letter placeholders.
- **Bible tests:** Given/When/Then scenarios in `bible/tests/` for each rule. For example: "Given a formula sounding a tuned C–E–G chord, When it runs, Then it produces effect X".
- **Provisional physics:** a placeholder mapping in the simulator, with any numbers in `config/physics.properties`. It reports the effect per piece or per circuit, and the workbench shows it in the results panel, and later on the tablet (see [formula-generator-guide.md](formula-generator-guide.md)).
- **Generator:** once effects exist, the designer can take an effect as its input instead of a chord.

## Guard rails

- Use no names, terms or exact mechanics from *Mother of Learning*. Elements, schools and spell names must be original.
- Keep it consistent with the laws. Every effect spends processed mana and returns it to raw, and nothing is free.
- Prefer rules that read the simulator's existing outputs, so they can be tested right away.
- Decide the octave rule (see [handover.md](handover.md)) before rules that depend on exact octaves.
