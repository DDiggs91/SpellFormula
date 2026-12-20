# spellFormula

An original magic system for designing spell formulas, run as a real simulation with its own physics. Inspired by *Mother of Learning*, but it must take **no** names, terms or exact mechanics from it.

## How the pieces relate

1. **The Bible** ([bible/](bible/)) is the source of truth for how the world works. Rules and code come from it.
2. **Bible tests** ([bible/tests/](bible/tests/)) are Given/When/Then scenarios the simulation must eventually satisfy. Undecided values are capital-letter placeholders (X, B, W), listed in each file.
3. **Provisional physics** ([docs/provisional-physics.md](docs/provisional-physics.md)) holds *placeholder* formulas so the workbench can compute something now. It is **not** part of the Bible. Every number is in [config/physics.properties](config/physics.properties).
4. **The workbench** (Java + a small web UI) runs the provisional physics on formulas saved in [formulas/](formulas/).

## Working rule: design with the user

Never invent Bible rules alone. Propose or ask about one rule at a time, and write to the Bible only what the user has agreed. (A full invented draft was rejected once.) The same goes for replacing provisional physics with "real" rules.

## Bible summary

- **[01-laws.md](bible/01-laws.md)**
  - Law 1, Conservation: mana is raw (environmental) or processed (stored, such as in a battery). Effects return processed mana to raw.
  - Law 2, Processing: only processed mana turns raw into processed, through glyphs that need a spark. Capacity, wear, raw supply and storage all limit it.
  - Law 3, Potential: processed mana leaks back to raw. Batteries trade a slower leak for output or storage.
  - Law 4, Wear: flowing mana wears a formula. Correcting patterns extend its life but cost more mana than they save.
  - Glyphs are established patterns, not laws. Only batteries are in scope, not people.
- **[02-resonance.md](bible/02-resonance.md)**
  - Flowing mana *hums*, and neighbouring paths interact only through it. Induction across gaps follows consonance.
  - There are 12 foundational glyphs, one per chromatic note (A=440, equal temperament), named by Greek letter: α=C, β=C♯, Γ=D, Δ=D♯, Η=E, λ=F, μ=F♯, π=G, Σ=G♯, υ=A, φ=A♯, χ=B. Size and similar neighbours make a glyph "louder".
  - Chords of glyphs produce effects. The formula settles into a whole-formula resonance that depends on glyph order and spacing.
  - Tuning is possible only by adding or changing glyphs. Forcing a mismatched resonance causes extra wear.

## Code

The project uses Java 25 and Maven, with Gson as its only runtime dependency. The package is `com.example.spellformula`.

- [App.java](src/main/java/com/example/spellformula/App.java): entry point. It starts `WorkbenchServer` on localhost:8080, or on the port given as the first argument.
- `engine/`
  - [Simulator.java](src/main/java/com/example/spellformula/engine/Simulator.java): the provisional physics, a port of `experiments/sheet.py`. It solves the whole sheet's vibration in one pass and picks what each piece sounds. Unlinked runs of samples are merged into exact longer pieces (counted with Wittrick-Williams), and the frequency scan runs in parallel.
  - `Formula`: battery + nodes (`glyph`, `joint`, `output`) + lines between node indices (-1 = the battery). This covers Y/X splits, dead ends and separate paths.
  - [PatternNotation.java](src/main/java/com/example/spellformula/engine/PatternNotation.java): builds a formula from sheet.py's notation (`a--Y(--a, --a-); a---a @ 3, 1`). It uses note letters a–g, # for sharp, and capitals for size 2.
  - `GlyphType` and `Note`: the 12 glyphs and pitch math.
  - `Physics`: loads and saves the properties.
  - `Report`: simulation output.
- `web/`
  - [WorkbenchServer.java](src/main/java/com/example/spellformula/web/WorkbenchServer.java): JDK `HttpServer`. Routes are `/api/glyphs`, `POST /api/simulate`, `POST /api/pattern`, `/api/settings`, `/api/formulas[/NAME]` (GET/PUT/DELETE) and static files.
  - UI files are in [src/main/resources/web/](src/main/resources/web/) (vanilla JS). It has **Compare** and **Settings** tabs.
  - The sheet has a pattern box and draws each line's wave. Blue arrows show how a glyph (size) or line (length) pushes its piece's pitch. Orange arrows show whether the pitch is sharp or flat of each glyph's own note.
  - The results panel lists each piece's top 5 candidates with their strengths, so near-ties are visible.
  - Drawing: pick a piece and click; it joins on to the selected point. Esc deselects, so the next piece starts a separate path. Shift-click toggles a line.
- Tests:
  - [SimulatorTest.java](src/test/java/com/example/spellformula/engine/SimulatorTest.java) checks every sheet.py case against `src/test/resources/sheet-cases.txt`, which is sheet.py's own output. If sheet.py's rules or `CASES` change, regenerate that file. It also checks chords, reach, touching/crossing, the split limit, and push against actually resizing a glyph.
  - [AppTest.java](src/test/java/com/example/spellformula/AppTest.java) is a server smoke test.
- Saved formulas are JSON files in `formulas/`, with `name`, `battery {x,y}`, `nodes [{kind,type,size,x,y}]` and `lines [{from,to}]`. Glyph `type` uses enum names such as `UPSILON`, `BETA` and `ETA`.

## Experiments

[experiments/standing_wave.py](experiments/standing_wave.py) is a Python prototype of a candidate replacement for the resonance rules. It isn't in the Bible or the workbench yet.
- The formula's lines vibrate as one body. The battery end is still, and outputs and dead ends are open.
- Glyphs are points on the wave that draw it toward their note.
- Branching uses `Y(...)` (2 branches) and `X(...)` (3 branches).
- Its docstring explains the rules and the pattern notation. Its `CASES` list holds the test patterns the user wants to give distinct results.

[experiments/sheet.py](experiments/sheet.py) (numpy) is the next step: the whole sheet solved as one system with real 2D positions. It is a single solve, with no back-and-forth.
- **Gaps:** the hum links nearby lines across gaps, fading as 1/d² and reaching zero at `REACH` = 5. The link also stiffens the lines it joins, so a nearby line changes a formula even if it barely moves (the user wants this kept). Lines may not touch except at junctions.
- **Chords:** each connected piece (the battery's network or a separate path) sounds its own single vibration, so separate paths make chords.
- **Selection:** a piece's vibration is chosen by share × hold. Battery drive decides only whether a piece is powered, and how loud. The run lists each piece's top 5 candidates with their strengths, so near-ties (where a small change flips the pitch, which the user accepts) are visible. The workbench should show the same list once ported.
- **Reference check:** with `LINK = 0` and `SCORE = "glyphs"` it reproduces `standing_wave.py` exactly. Keep that check passing.
- **Java:** ported into `Simulator.java`, which is now the reference the workbench uses. Prototype new rules here first, then port them.

## Commands

```bash
mvn verify                 # build and run tests
mvn compile exec:java      # run the workbench at http://localhost:8080 (run from the repo root; it uses the relative paths config/ and formulas/)
```

## Current state and known gaps

- The provisional physics does not yet model mana flow, wear or lifetimes. The old chain-only rules were removed, since there is no agreed rule for mana splitting at junctions. It also lacks the chord→effect mapping, correcting patterns and change over time.
- There is no Bible test file for Law 2 (processing) yet.
- Git: the remote is https://github.com/DDiggs91/SpellFormula, a **SHA-256** repo. Clone or init it with `--object-format=sha256`. `target/` is ignored.
- When the Bible or the physics changes, update this file, [docs/provisional-physics.md](docs/provisional-physics.md) and the setting comments in `config/physics.properties` to match.
