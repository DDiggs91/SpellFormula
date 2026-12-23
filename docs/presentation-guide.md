# Guide: the artifact viewer

A second web page, beside the workbench, that shows a formula as a carved stone artifact. It is for looking only: no drawing, editing or panels. It is for the user's own enjoyment.

The first version is built: `viewer.html`, linked from the workbench's header as **Artifact viewer**. The choices below were agreed on 2026-12-22. It is a look, not a rule of the world, so none of it belongs in the Bible.

## Principles

- **An artifact, not a diagram.** It should look like a real carved object.
- **Exactly the JSON.** Every point and line is where the formula puts it. Nothing decorative may look like a line or a glyph.
- **The glow comes from the simulation.** Color is the note, brightness is the power.

## The stone

- Dark slate, against a plain near-black backdrop.
- A formula's objects (plates, cubes, staffs, spheres) are the stones. A formula with no objects is carved into a slab cut to fit it.
- Lines are thin grooves. Unpowered, they are plain depressions in the stone.

## Parts

| Part | Look |
|---|---|
| Line | A thin groove |
| Glyph | Its Greek letter in a circle, redrawn as grooves whose strokes run out to the circle, so letter and circle are one channel the light flows through. The circle grows with the glyph's `size` |
| Joint | A small empty circle on the groove, like -o- |
| Battery | A solid circle (for now) |
| Output | The groove simply ends (to be designed later) |
| Line off any surface | A thread of light. Unpowered, a very faint gray line |

## Power and light

- Powered, the glow fills the depressions.
- **A groove takes the color of the note its piece sounds.** All grooves of one piece share it.
- **A glyph takes the color of its own note**, so a glyph whose note differs from its path's stands out.
- **The 12 notes go round the color wheel in order.** A note has the same color in every octave, and a pitch between two notes blends between their colors.
- **The glow is even along a groove.** The wave decides the output but is not drawn.
- **Brightness follows power.** The simulator has no mana flow yet, so this is the piece's loudness.
- A silent piece stays dark.
- No pulsing or flickering in the first version.

## Controls

- Drag to orbit and rotate, scroll to zoom. It does not turn on its own.
- Click to power the artifact on or off.
- A picker of saved formulas, hidden until the mouse is over it.

## How it is built

The code is in `ui/src/ts/viewer/` (see [CLAUDE.md](../CLAUDE.md)). It uses only the existing API: `GET /api/formulas`, `GET /api/glyphs` and `POST /api/simulate`.

- **The carvings are shaded, not dug.** The stone's shader lights walls and a floor as if the stone dipped there. This stays sharp up close and works the same on plates, staffs and spheres, and over their edges.
- **Lines, circles and letters merge.** None is drawn over another. Each adds how near it is to one shared picture, and the stone is cut and lit from the sum. Where a groove meets a circle there is one channel with slightly rounded corners, and the two colors blend at the join. Threads of light merge the same way, separately from the carvings, so two that cross in the view also blend.
- **The stone appears at once** and the simulation runs meanwhile. A formula with more than 100 points is simulated only when it is first powered, since that can take many minutes.
- **The 12 letters** are drawn as strokes in `letters.ts`, in a circle of radius 1. Changing a glyph's shape means moving its points there.
- A crowded formula gets finer grooves, smaller joints and closer light.

## Chosen while building, open to change

- **Color wheel:** C is red, then on through orange, yellow, green, blue and violet to B, pink. All 12 are about equally bright, so brightness says only how loud a piece is.
- **Brightness curve:** logarithmic. Loudness 1 is full, 0.1 about two thirds, 0.01 about a third.
- **Powering up:** everything fades in together over 1.4 seconds.
- **Battery:** glows in its path's color.
- **Grooves run into the edge** of a glyph's or joint's circle and stop there, so the middle of a joint stays empty.
- **A joint a thread rises from** is a filled socket, so the thread stands in its light.
- **With no objects,** the slab lies at the height most points share; any others float.
- **With objects,** anything on none of them is a thread of light. Its marks turn to face you.

## Open

- **Battery and output designs.**
- **Octave tuners** are not shown.
- **Later:** motion, and saving a picture.

This replaces the flat tablet in Step 1 of the [formula generator guide](formula-generator-guide.md).
