# Guide: moving formulas into 3D

A plan for formulas carved onto 3D objects: staves, cubes, spheres and two-sided plates. How the hum and lines behave on a curved or folded surface is physics, so each rule below is a question for the user.

**Status (2026-12-21).** Decided: **formulas live in free 3D space** (option 2 below, "option A" when it was put to the user). Lines are straight segments, every distance is 3D, and a line that follows a curve is a chain of straight lines. Surfaces only help with layout. Done: step 1, 3D geometry. The simulator, circuit splitting and grading work in 3D, and every sheet case sounds identical when turned and moved off the sheet. The hum passes straight through material at full strength, whatever the material (agreed).

## Two ways to think about it

1. **Formulas live on a surface.** Lines are carved into the object's skin: around a staff, over a cube's faces, across a sphere, on either side of a plate. Distances along the surface matter for lines. For the hum, it's a choice: through the material, or around the surface.
2. **Formulas live in free space.** Points can float anywhere, as in a wire sculpture, and the object is only a mounting.

Option 1 fits "carved" and the tablet look. Option 2 is the more general case. **Chosen: option 2**, with surfaces as a layout aid on top, so a carved formula is a free-space formula whose points sit on a surface.

## What changes in the simulation

The simulator already handles lines as real lengths and links them by distance, so most of it generalises:

- **Line length:** 3D distance, or distance along the surface for lines that bend over it.
- **Hum distance:** 3D segment-to-segment distance (`BoardSimulator.distance` and the simulator's link code become 3D). The key rule to decide is whether the hum passes **through** the object:
  - through a cube or a plate, linking opposite faces;
  - only around the surface;
  - weakened by the material, with a new setting for how much.
- **Touching and crossing:** in 3D, lines rarely cross exactly, so the "closer than `link.touch`" check does the work.
- **Circuits:** splitting into circuits by reach works unchanged in 3D.

## Each shape, and the questions it raises

| Shape | Natural formulas | Questions |
|---|---|---|
| **Staff** (cylinder) | Lines spiralling around it or running along it, rings of glyphs | Does a full ring, closing on itself, make a new kind of line with no ends? |
| **Cube** | A formula per face, lines wrapping over edges | Does an edge bend the wave, or change it like a joint? Do faces link through the cube? |
| **Sphere** | Great circles, bands, a formula covering the whole surface | Closed loops again; is there a "pole"? |
| **Plate** (two-sided) | A formula on each side, linked through the plate | How much does thickness weaken the hum? Can a line pass through a hole to the other side? |

**Closed loops** (decided 2026-12-21): a loop is an ordinary line. The wave runs round it, its glyphs pin where its still points fall, and a loose ring, like any separate path, needs at least one glyph. A special "ward ring" rule (for example, slower leak) was put aside; it could come later, with mana flow.

## Steps

1. **3D geometry, no new rules (done).**
   - `engine/Geometry` holds 3D point and segment distances.
   - `Formula` has z, and `checkBoard` allows any z.
   - The intent has `maxDepth`, and board notation takes `@x,y,z`.
   - The sheet is a top-down view that labels off-sheet points with their z, and the Selected panel edits z.
   - Tests: every sheet case turned and moved; a line passing over another; batteries stacked in z.
2. **Rules, one question at a time** (the questions below): closed loops (done: ordinary lines), material (done: it doesn't weaken the hum), shape (done: means nothing), several circuits on one object (done: allowed if out of reach). All of step 2 is decided.
3. **Surfaces as layout:** a `surface` field (`plate`, `staff`, `cube`, `sphere` and its size). Points are stored in 3D but placed on the surface, and curved lines become chains of segments. The flat sheet is a one-sided `plate`.
4. **Editing on the unfolded surface:** a cube's net, an unrolled staff, a sphere's map, a plate's two sides side by side.
5. **A 3D view:** Three.js, with the tablet look carried over as carved grooves.
6. **Comparison boards in 3D:** for example, a plate with a formula on each side against the same formulas apart, and a ring against an open line of the same length.

## Questions for the user

1. ~~Surface-carved formulas only, or free 3D wire formulas too?~~ Free 3D, with surfaces as a layout aid (2026-12-21).
2. ~~Does the hum pass through an object's material, and does the material matter (stone, wood, metal)?~~ It passes straight through at full strength, and the material doesn't matter (2026-12-21).
3. ~~What should a closed loop do?~~ Nothing special: a loop is an ordinary line (2026-12-21).
4. ~~Does an object's shape itself mean something, such as a staff focusing or a sphere radiating, or is it just a surface to carve on?~~ No: shape is only where the points sit (2026-12-21).
5. ~~Should one object be one circuit, or can an object hold several batteries out of each other's reach?~~ Several batteries, as long as they're out of each other's reach, as on a board today (2026-12-21).
