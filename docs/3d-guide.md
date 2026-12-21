# Guide: moving formulas into 3D

A plan for formulas carved onto 3D objects: staves, cubes, spheres and two-sided plates. How the hum and lines behave on a curved or folded surface is physics, so each rule below is a question for the user.

**Status (2026-12-21).** Decided: **formulas live in free 3D space** (option 2 below, "option A" when it was put to the user), and **lines follow the surface they're carved on**. There are three kinds of surface: flat (box faces: plates and cubes), sphere and cylinder (staves). A line between two points on one curved surface is a great-circle arc or a helix, not a chain of joints, so the 3D view can draw true curves. A curved line vibrates like a straight line of the same length. Hum distances are straight through the material, at full strength, whatever the material. Done: step 1 (3D geometry), step 3a (objects and curved lines in the format and the engine) and step 3b (editing on the unfolded surface) and step 5 (the 3D view, for looking: points are placed and moved in the flat views).

## Two ways to think about it

1. **Formulas live on a surface.** Lines are carved into the object's skin: around a staff, over a cube's faces, across a sphere, on either side of a plate. Distances along the surface matter for lines. For the hum, it's a choice: through the material, or around the surface.
2. **Formulas live in free space.** Points can float anywhere, as in a wire sculpture, and the object is only a mounting.

Option 1 fits "carved" and the tablet look. Option 2 is the more general case. **Chosen: option 2, with lines that follow surfaces.** Points live in free space, and a line between two points on the same curved surface follows it, so carved formulas get option 1's look without option 1's surface-distance physics.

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
3. **Objects and curved lines (3a done).** `objects` (box, sphere, cylinder) and `on` in the format, checked by `format/Surfaces`; `engine/Curve` gives arcs and helices, used for length, sampling, crossing and circuit splitting. Four `Objects` comparison boards: a plate with a formula on each side (1 thick, linked, against 6 thick, apart), a ring round a staff against straight lines, a line down a sphere against straight lines, a line over a cube's edge against the same line flat (identical).
4. **Editing on the unfolded surface (3b done).** The View picker shows top-down or one object unfolded: a box's net, a staff's unrolled side with its ends as discs, a sphere's map; seams are dashed. Clicks place points on the surface and drags slide them along it; lines and waves are drawn along their curves (`ui/src/ts/geometry.ts` copies the engine's curve rules; `sheet/surface.ts` holds the projections). Add-object buttons make a plate, cube, staff or sphere. A line from one face of a box to another still needs a point placed on the edge by hand.
5. ~~**A 3D view:** Three.js, with the tablet look carried over as carved grooves.~~ Done: "3D" in the View picker (`ui/src/ts/view3d/scene.ts`). Objects are stone solids; lines are inlays in their piece colour, sunk in a dark carved channel on objects; glyphs are discs carved with their rune, coloured by detune; waves swing along the surface normal. Orbit, pan, zoom and click to select. Editing stays in the flat views.
6. **More comparison boards in 3D**, as new questions come up.

## Questions for the user

1. ~~Surface-carved formulas only, or free 3D wire formulas too?~~ Free 3D, with surfaces as a layout aid (2026-12-21).
2. ~~Does the hum pass through an object's material, and does the material matter (stone, wood, metal)?~~ It passes straight through at full strength, and the material doesn't matter (2026-12-21).
3. ~~What should a closed loop do?~~ Nothing special: a loop is an ordinary line (2026-12-21).
4. ~~Does an object's shape itself mean something, such as a staff focusing or a sphere radiating, or is it just a surface to carve on?~~ No: shape is only where the points sit (2026-12-21).
5. ~~Should one object be one circuit, or can an object hold several batteries out of each other's reach?~~ Several batteries, as long as they're out of each other's reach, as on a board today (2026-12-21).
