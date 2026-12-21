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

Java 25 and Maven (Spring Boot 4.2 parent), plus a TypeScript UI built with npm (Node 24, in the dev container). Java package `com.example.spellformula`. Three Maven modules:

- **[engine/](engine/)**: the physics and the formula format. No Spring. Runtime dependencies: Jackson 3 and networknt json-schema-validator.
  - [Simulator.java](engine/src/main/java/com/example/spellformula/engine/Simulator.java): the provisional physics (see "Resonance model" below). It solves the whole sheet's vibration in one pass and picks what each piece sounds. Unlinked runs of samples are merged into exact longer pieces (counted with Wittrick-Williams), and the frequency scan runs in parallel.
  - `Formula`: the simulator's own model: battery + nodes (`GLYPH`, `JOINT`, `OUTPUT`) + lines between node indices (-1 = the battery). Nodes keep their JSON id, and `Report` names glyphs and line ends by id.
  - `format/BoardSimulator`: the entry point for a whole document. It splits a board with several batteries into circuits (a battery plus everything joined by lines or within the hum's reach), solves each alone and merges the reports. Batteries in one circuit are refused: there is no rule for that yet.
  - `GlyphType` and `Note`: the 12 glyphs and pitch math. `Physics`: loads and saves the properties. `Report`: simulation output.
  - `format/Evaluator`: grades a board against its `intent` (not physics), each circuit separately: accuracy (points on a curve, half at `eval.halfPointsCents`), loudness, balance, margin, unwanted notes, size, glyph cost; efficiency, lifetime and battery output are listed as not modelled. No single overall score. See [docs/effectiveness-guide.md](docs/effectiveness-guide.md); `tools/Evaluate.java` prints a table.
  - `format/`: [FormulaFormat.java](engine/src/main/java/com/example/spellformula/format/FormulaFormat.java) reads and writes `FormulaDocument`. Checks are layered: `read` = schema + unique ids + lines name real nodes + points and lines fit their objects (`Surfaces`); `checkBoard` = the current simulator's limits (at least one battery); then the simulator's own layout checks. Schema problems are reported as JSON Pointers (`/nodes/3: required property 'size' not found`).
- **[ui/](ui/)**: the workbench page. `npm run build` (run by Maven) generates types from the schema, type-checks, compiles `src/ts/` to `dist/js/` and copies `src/index.html`, `src/css/` and `src/static/` (examples) into `dist/`. Maven packages `dist/` as `/static` for Spring Boot. HTML, CSS and TS are separate files; no inline scripts or styles, and TS builds DOM with `h()`/`s()` from `dom.ts` rather than HTML strings.
  - `src/ts/`: `main.ts` (wiring), `events.ts` (event bus: modules talk through `formula`, `selection`, `view`, `report`, `placing`, `saved` events), `state.ts`, `api.ts`, `types.ts` (API shapes; formula types come from `generated/formula.ts`, made by `json-schema-to-typescript` and git-ignored), `formula.ts` (document editing), `geometry.ts` (a copy of the engine's curve and surface rules, so the sheet draws curves without the server; keep it in step with `engine/Curve` and `format/Surfaces`), `format.ts`, `simulation.ts`, `sheet/` (`view`, `draw`, `interaction`, `surface`: the projections), `panels/` (`palette`, `objects`, `json-panel`, `selected`, `results`, `grades`, `compare`, `settings`, `header`).
  - Build scripts in `ui/scripts/` are TypeScript run directly by Node.
  - The sheet draws each line's wave. Blue arrows show how a glyph (size) or line (length) pushes its piece's pitch. Orange arrows show whether the pitch is sharp or flat of each glyph's own note. The results panel lists each piece's top 5 candidates with their strengths, so near-ties are visible. When the formula has an intent, an Effectiveness section at the top of the panel shows each circuit's notes (intended → sounded) and a bar per measure. The intent is edited in the Formula JSON box; there is no form for it.
  - Views: the toolbar's View picker shows the board top-down (object outlines, curved lines drawn as curves) or one object's unfolded surface: a box as a cross-shaped net (top in the middle, bottom below the +y side), a cylinder as its unrolled side (seam at the back, dashed) with its ends as discs, a sphere as a map (longitude across, latitude up). In an object's view only the points on it are drawn (the hint under Objects names the others and which of its points they join), clicks place points on its surface (setting `on`) and drags slide them along it. The Objects buttons add a plate, cube, staff or sphere; sizes are edited in the JSON box.
  - Drawing: pick a piece and click; it joins on to the selected point (except a battery, which starts a circuit of its own). The Connect tool (or shift-click) joins or unjoins two existing points. Joining points on two faces of a box that meet, or a staff's end and side, puts a joint on the edge where the way round is shortest (`geometry.edgePoint`, `formula.joinNodes`); opposite faces and opposite points still need a point added by hand. Esc deselects, so the next piece starts a separate path. Shift-click toggles a line. The **Formula JSON** box shows the formula and accepts edits or pasted formulas (checked by the server). Examples are JSON files in `ui/src/static/examples/` listed in `index.json`. The `compare-*.json` boards each show a single comparison, with 1 to 3 circuits on one board. They are generated from `engine/src/test/resources/comparisons.json`, where a circuit is a sheet case, a fixture (the only way to use objects) or written out as paths (notation explained in `ui/scripts/build-comparisons.ts`); run `cd ui && npm run gen:comparisons` after changing it or the cases. Keep each board to one comparison (the user found one big board too cluttered). **Compare** and **Settings** tabs.
- **[server/](server/)**: Spring Boot app ([App.java](server/src/main/java/com/example/spellformula/App.java)), localhost:8080 only. [ApiController.java](server/src/main/java/com/example/spellformula/web/ApiController.java): `GET /api/glyphs`, `POST /api/simulate` (the report's fields plus `evaluation`, the grades when the formula has an intent, else null), `GET/PUT /api/settings`, `GET /api/formulas`, `PUT/DELETE /api/formulas/{name}`, `GET /schema/formula.schema.json`. Errors are `{"error": summary, "problems": [...]}`. File locations: `spellformula.settings-file` and `spellformula.formula-dir` in `application.properties`, relative to the working directory (the repo root).
- **Formula format**: [schema/formula.schema.json](schema/formula.schema.json) (JSON Schema 2020-12) is the single source of truth, used by the Java validator and the TS type generator. A formula is `{schemaVersion: 1, name?, nodes: [...], lines: [{from, to}]}`; a node is `{id, kind: battery|glyph|joint|output, position: {x, y, z}, on?}`, and glyphs add `glyph` (enum name such as `UPSILON`), `size` and an optional `tuner: {octave}`. An optional top-level `objects` list holds the boxes, spheres and cylinders (`{id, shape, position (centre), width/height/depth | radius | radius/length/axis}`) points can be `on`. An optional top-level `intent` says what the formula should do: `notes` (`A4`, `C#5`, or `E` for any octave) plus optional `minLoudness`, `maxWidth`, `maxHeight`, `maxDepth`, `minEfficiency`, `minLifetimeHours`, `maxBatteryOutput`; on a multi-battery board it applies to each circuit. The schema allows any 3D layout and any number of batteries; the current limits live in `FormulaFormat.checkBoard` and `BoardSimulator`. Saved formulas in `formulas/` use this format. The old pattern notation (`a--Y(--a, --a-)`) is gone; it survives only as test case names.
- Tests:
  - [SimulatorTest.java](engine/src/test/java/com/example/spellformula/engine/SimulatorTest.java) checks every reference case in `engine/src/test/resources/sheet-cases.json` (expected numbers re-recorded from the Java output when the search widened from ±700 cents to the whole piano, again for the no-pitch-from-floating rule, and loudness only for leak balance; case names are in the old pattern notation). If the resonance rules change on purpose, update the expected numbers from the Java output. It also checks chords, reach, touching/crossing, the split limit, and push against actually resizing a glyph.
  - [FormulaFormatTest.java](engine/src/test/java/com/example/spellformula/format/FormulaFormatTest.java): schema, id and current-limit checks.
  - [EvaluatorTest.java](engine/src/test/java/com/example/spellformula/format/EvaluatorTest.java): grading against an intent, using the 13 comparison boards that carry one (set as `"intent"` in `comparisons.json`).
  - [BoardSimulatorTest.java](engine/src/test/java/com/example/spellformula/format/BoardSimulatorTest.java): splitting a board into circuits. [SurfacesTest.java](engine/src/test/java/com/example/spellformula/format/SurfacesTest.java): objects, `on` checks and curved lines (a line wound round a staff sounds like a straight one of the same length); `CurveTest`: arc and helix geometry. [ComparisonBoardsTest.java](engine/src/test/java/com/example/spellformula/format/ComparisonBoardsTest.java): every circuit on a comparison board gives the same result as alone, and every sheet case is on some board.
  - [AppTest.java](server/src/test/java/com/example/spellformula/AppTest.java): Spring Boot smoke test over HTTP. It also simulates every UI example.

## Resonance model (provisional)

The whole sheet is solved as one system with real 3D positions, in a single solve with no back-and-forth.
- **Space (agreed):** formulas live in free 3D and all hum distances are straight 3D lines (`engine/Geometry`), so the hum passes through material at full strength; the material doesn't matter, and an object's shape means nothing in itself. An object may hold several circuits if they're out of each other's reach. `SimulatorTest` checks every sheet case sounds the same turned and moved in 3D. The sheet's top-down view labels off-sheet points with their z, and the Selected panel edits z. Board notation takes `@x,y,z`.
- **Objects and curved lines (agreed):** a formula may list `objects` (box, sphere, cylinder) and a node may sit `on` one. A line between two points on the same curved surface follows it the shortest way (`engine/Curve`: a great-circle `Arc` on a sphere, a `Helix` round a cylinder, straight on the unrolled side); other lines are straight. A curved line vibrates exactly like a straight line of the same length (its length is measured along the surface); only where it lies changes the hum. `format/Surfaces` checks points are on their surface (within 0.01), refuses a line between two faces of one object (put a joint on the edge) and a line between opposite points (add a point between). Two rim points of a cylinder join round the rim. Joints are invisible to the wave, so bends cost nothing.
- **Loops (agreed):** a closed ring is an ordinary line; no special rule. The `Loops` comparison boards show a ring against an open line and a bare ring against one pinned by a glyph; the `Objects` boards show a plate with a formula on each side, a ring round a staff, a line down a sphere and a line over a cube's edge, each against its straight or flat version.
- The formula's lines vibrate as one body. The battery end is still, and outputs and dead ends are open. Glyphs are points on the wave that draw it toward their note.
- **Gaps:** the hum links nearby lines across gaps, fading as 1/d² and reaching zero at reach = 5. The link also stiffens the lines it joins, so a nearby line changes a formula even if it barely moves (the user wants this kept). Lines may not touch except at junctions.
- **Chords:** each connected piece (the battery's network or a separate path) sounds its own single vibration, so separate paths make chords. A separate path floats free, so moving as a whole gives it no pitch: its mean height is taken out before share and hold (`withoutBounce` in `Simulator`). A separate path with lines must have a glyph (refused otherwise), and one the hum can't reach from the battery's piece is silent.
- **Selection:** a piece's vibration is chosen by share × hold. Battery drive decides only whether a piece is powered, and how loud.
- **Loudness (leak balance):** share × d/(d + `hum.leak`), with d the mode's drive over the best drive: the battery pumps in, the hum leaks back to raw (Law 3). Most separate paths now land at 0.1–0.9 instead of 1/300 to 1/3000+ of the battery line; very weakly coupled ones stay faint.
- **Octave tuner (optional, on a glyph node: `"tuner": {"octave": 4}`):** the glyph draws and holds only within that octave of its note. Cost: wear `tuner.wear` (reported only, since wear isn't modelled). Shown as a dashed purple ring. In the UI the Tuner tool wraps a clicked glyph in a tuner (or takes it off), starting at the octave nearest what its piece sounds now (`ui/src/ts/tuner.ts`); the Selected panel has a checkbox and an octave picker with each octave's Hz. Six `compare-tuner-*` boards (group "Octave tuners") show what it does and doesn't fix; in board notation a tuned glyph is `A4*size@x,y`. Each piece's top 5 candidates are listed with their strengths, so near-ties (where a small change flips the pitch, which the user accepts) are visible.

## Commands

```bash
mvn verify                                  # build everything (runs npm in ui/) and run the tests
mvn verify -Dskip.npm                       # same, reusing ui/dist (faster when only Java changed)
mvn compile spring-boot:run                 # run the workbench at http://localhost:8080 (from the repo root)
mvn compile spring-boot:run -Dspring-boot.run.profiles=dev   # serve the UI live from ui/dist
cd ui && npm run watch                      # with the dev profile: rebuild the UI on every change
cd ui && npm run typecheck                  # regenerate schema types and type-check only
```

Pass another port with `-Dspring-boot.run.arguments=--server.port=9090`.

## Current state and known gaps

- The provisional physics does not yet model mana flow, wear or lifetimes. The old chain-only rules were removed, since there is no agreed rule for mana splitting at junctions. It also lacks the chord→effect mapping, correcting patterns and change over time.
- There is no Bible test file for Law 2 (processing) yet.
- Git: the remote is https://github.com/DDiggs91/SpellFormula, a **SHA-256** repo. Clone or init it with `--object-format=sha256`. `target/`, `ui/node_modules/`, `ui/dist/` and the generated TS types are ignored.
- When the Bible or the physics changes, update this file, [docs/provisional-physics.md](docs/provisional-physics.md) and the setting comments in `config/physics.properties` to match.
