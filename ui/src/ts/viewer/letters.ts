// The artifact viewer's glyphs: the 12 Greek letters redrawn as grooves whose strokes run out to the
// circle round them, so that letter and circle are one channel for the light to fill.

import type { GlyphType } from "../types.js";

type Point = [number, number];

/** A stroke through these points, in a circle of radius 1 (y up): straight between them, or a smooth curve. */
interface Stroke { points: Point[]; smooth: boolean }

const straight = (...points: Point[]): Stroke => ({ points, smooth: false });
const curved = (...points: Point[]): Stroke => ({ points, smooth: true });
/** The point of the circle at an angle in degrees, counterclockwise from the right. */
const rim = (degrees: number): Point => [Math.cos((degrees * Math.PI) / 180), Math.sin((degrees * Math.PI) / 180)];
/** The point of the circle straight above (or, for sign -1, below) x; and level with y. */
const above = (x: number, sign = 1): Point => [x, sign * Math.sqrt(1 - x * x)];
const beside = (y: number, sign = 1): Point => [sign * Math.sqrt(1 - y * y), y];

const LETTERS: Record<GlyphType, Stroke[]> = {
  // α: a loop whose tails cross and run on to the circle.
  ALPHA: [curved(rim(42), [0.36, 0.14], [0.08, -0.3], [-0.25, -0.42], [-0.55, 0], [-0.25, 0.42], [0.08, 0.3], [0.36, -0.14], rim(-42)),
    straight([-0.55, 0], rim(180))],
  // β: a stem from the circle, with two bowls.
  BETA: [curved(above(-0.38, -1), [-0.38, -0.4], [-0.38, 0.25], [-0.27, 0.58], [0, 0.7], [0.27, 0.55], [0.27, 0.27], [0, 0.1]),
    curved([0, 0.1], [0.36, 0], [0.46, -0.28], [0.25, -0.56], [-0.08, -0.58], [-0.38, -0.4]),
    straight([0, 0.7], rim(90))],
  GAMMA: [straight(above(-0.38, -1), [-0.38, 0.5], beside(0.5))],
  // Δ: its corners are on the circle.
  DELTA: [straight(rim(90), rim(212), rim(328), rim(90))],
  ETA: [straight(above(-0.45), above(-0.45, -1)), straight(above(0.45), above(0.45, -1)), straight([-0.45, 0], [0.45, 0])],
  LAMBDA: [curved(rim(125), [-0.3, 0.62], [-0.08, 0.2], [0.18, -0.38], [0.4, -0.7], rim(-48)), straight([-0.02, 0.07], rim(235))],
  MU: [straight(above(-0.45, -1), [-0.45, 0.5]),
    curved([-0.45, 0.1], [-0.38, -0.25], [-0.08, -0.42], [0.25, -0.28], [0.4, 0.1]),
    curved(above(0.4), [0.4, 0.5], [0.4, 0.1], [0.44, -0.25], [0.62, -0.42], rim(-24))],
  PI: [straight(beside(0.42, -1), beside(0.42)), curved([-0.3, 0.42], [-0.3, 0], [-0.36, -0.45], rim(238)),
    curved([0.3, 0.42], [0.3, 0], [0.36, -0.45], rim(-58))],
  // Σ: all four ends of its bars are on the circle.
  SIGMA: [straight(beside(0.62), beside(0.62, -1), [0.08, 0], beside(-0.62, -1), beside(-0.62))],
  // υ: a cup hung from the circle, draining to the bottom.
  UPSILON: [curved(rim(140), [-0.5, 0.42], [-0.44, 0], [-0.26, -0.32], [0, -0.42], [0.26, -0.32], [0.44, 0], [0.5, 0.42], rim(40)),
    straight([0, -0.42], rim(270))],
  PHI: [straight(rim(90), rim(270)),
    curved([0, 0.42], [0.36, 0.3], [0.52, 0], [0.36, -0.3], [0, -0.42], [-0.36, -0.3], [-0.52, 0], [-0.36, 0.3], [0, 0.42])],
  CHI: [curved(rim(140), [-0.45, 0.5], [0, 0], [0.45, -0.5], rim(-40)), straight(rim(52), rim(232))],
};

/** A stroke as short straight pieces; a curve is a Catmull-Rom spline through its points. */
function flatten({ points, smooth }: Stroke): Point[] {
  if (!smooth) return points;
  const out: Point[] = [points[0]!], n = points.length;
  const closed = Math.hypot(points[0]![0] - points[n - 1]![0], points[0]![1] - points[n - 1]![1]) < 1e-9;
  for (let i = 0; i + 1 < n; i++) {
    const b = points[i]!, c = points[i + 1]!;
    const a = points[i - 1] ?? (closed ? points[n - 2]! : b), d = points[i + 2] ?? (closed ? points[1]! : c);
    for (let s = 1; s <= 8; s++) {
      const t = s / 8;
      const at = (k: 0 | 1): number => 0.5 * (2 * b[k] + (c[k] - a[k]) * t + (2 * a[k] - 5 * b[k] + 4 * c[k] - d[k]) * t * t
        + (3 * b[k] - a[k] - 3 * c[k] + d[k]) * t ** 3);
      out.push([at(0), at(1)]);
    }
  }
  return out;
}

/**
 * How far each point of a size × size grid over the circle (from its lower left corner, row by row) is
 * from the middle of the letter's nearest stroke, in circle radii.
 */
export function letterDistances(letter: GlyphType, size: number): Float32Array {
  const pieces = LETTERS[letter].map(flatten).flatMap((ps) => ps.slice(1).map((p, i) => [...ps[i]!, ...p] as const));
  const out = new Float32Array(size * size);
  for (let row = 0; row < size; row++) {
    for (let column = 0; column < size; column++) {
      const x = ((column + 0.5) / size) * 2 - 1, y = ((row + 0.5) / size) * 2 - 1;
      let best = Infinity;
      for (const [ax, ay, bx, by] of pieces) {
        const dx = bx - ax, dy = by - ay, along = ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy || 1);
        const t = Math.min(1, Math.max(0, along)), ex = x - ax - dx * t, ey = y - ay - dy * t;
        best = Math.min(best, ex * ex + ey * ey);
      }
      out[row * size + column] = Math.sqrt(best);
    }
  }
  return out;
}
