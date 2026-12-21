# Guide: formulas in 3D, what is left

The agreed 3D rules (free 3D space, hum straight through any material, objects and lines that follow curved surfaces, loops as ordinary lines) are in [CLAUDE.md](../CLAUDE.md) and [provisional-physics.md](provisional-physics.md). The workbench has them all: objects in the format and the engine, editing on each object's unfolded surface, and a 3D view. This guide keeps only what is still open. Rules are physics, so each one is a question for the user.

## Open questions

1. **A hole through a plate.** Can a line pass through an object to its other side (a drilled hole), or must it always go round an edge? Today a line between points on two faces of one object is refused unless the faces meet at an edge (the editor then puts a joint on the edge).
2. **Turned objects.** Boxes are always square to the axes, and a staff lies along x, y or z. Should objects be turnable (a `rotation` in the format), or is that unnecessary while the formula can be built anywhere?

## Work still to do

1. **Two bends at once.** Joining points on opposite faces of a box, or on the two ends of a staff, still needs a point placed on an edge by hand; so does a line between exactly opposite points of a sphere or a staff. The editor could add the two joints (or the midpoint) itself, as it already does for faces that meet.
2. **Editing in the 3D view.** The 3D view is for looking: points are placed and moved in Top-down or an object's view. Placing on the surface under the mouse, and dragging along it, would let the whole formula be built in 3D.
3. **The UI's copy of the geometry.** `ui/src/ts/geometry.ts` repeats the engine's curve and surface rules (`engine/Curve`, `format/Surfaces`) so the sheet draws curves without the server. Nothing checks they agree except by hand (the line lengths were compared on every example once). A shared test file of cases both sides run would keep them in step.
4. **More comparison boards in 3D**, as new questions come up.
