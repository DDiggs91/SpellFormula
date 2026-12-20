# Guide: evaluating how effective a formula is

A plan for scoring formulas, so they can be compared and a generator can optimise them. This is not a Bible rule: what counts as "effective" is the user's call, decided one question at a time.

## The idea

Effectiveness is how well a formula does what it was made for, against what it costs. It splits into parts. Some can be measured now. Others wait on Bible rules that don't exist yet: mana flow, wear, and chord effects (see [chord-effects-guide.md](chord-effects-guide.md)).

## Measures

| Measure | What it asks | Available | From |
|---|---|---|---|
| **Accuracy** | Does each piece sound the intended note? | Now | Cents off the target, per piece |
| **Stability** | Would a small change flip a note? | Now | Runner-up ratio, plus pushes: cents moved per small change in a glyph's size or a line's length |
| **Balance** | Are a chord's notes heard together? | Now | Loudness ratios between pieces. Separate paths are currently 1/200 to 1/2000 as loud as the battery line |
| **Compactness** | How much tablet does it take? | Now | Bounding box, total line length, glyph count and total size |
| **Isolation** | Does it disturb or get disturbed by neighbours? | Now | How far its pitches move when it sits next to another formula, as `ComparisonBoardsTest` already checks |
| **Efficiency** | Effect gained per unit of mana | Later | Needs the mana-flow and effect rules |
| **Lifetime** | How long until wear breaks it? | Later | Needs wear (Law 4). The Bible already says a forced, mismatched resonance causes extra wear, which would tie detune to lifetime |
| **Effect strength** | How strong is the result? | Later | Needs the chord-to-effect mapping |

A useful test of tolerance: jitter every position and size by a small random amount, then measure how often each note survives. That counts as "robust to hand-carving errors", which fits the tablet idea.

## Combining measures

- **Pass or fail gates first.** For example: every note within N cents, no piece silent, every runner-up below R. A formula that fails a gate isn't ranked.
- **Then a score**, either a weighted sum of the normalised measures, or a list of trade-offs. A list shows the best options across, say, stability against compactness, and leaves the choice to the user.
- Avoid a single magic number until the mana and wear rules exist. Until then, show the parts.

## Where it fits in the code

- **Engine:** a new `Evaluator` that takes a `FormulaDocument`, its intended notes, and settings. It returns an `Evaluation` with each measure, its value and its pass/fail state. The jitter test reuses `BoardSimulator`, run in parallel like the frequency scan.
- **Server:** `POST /api/evaluate`, taking `{formula, intent}`.
- **UI:** an "Effectiveness" card in the results panel showing each measure with a bar, so failing gates are obvious. The tablet view could carry an overall mark.
- **Tests:** score the three well-tuned chord boards and a few deliberately poor formulas, and check the ranking is sensible.
- **Generator** ([formula-generator-guide.md](formula-generator-guide.md)): the designer already optimises the runner-up ratio, and it would optimise the `Evaluator` score instead.

## Questions for the user

1. What should "effective" mean first: accurate, stable, loud, small, or long-lived? Which comes first if they conflict?
2. How many cents off still counts as "in tune"? The tuned boards are within 0.05 cents, but carving by hand would be far rougher.
3. Should faint notes count against a chord, or is faintness only a matter of loudness, not effectiveness?
4. Is robustness to small carving errors a goal in the world? It would make stability the headline measure.
5. Later: should wear and efficiency become Bible rules that feed this score, as Laws 2–4 suggest?
