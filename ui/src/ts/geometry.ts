// Lines in 3D, as the engine sees them (engine Curve and format Surfaces): a line between two points on
// the same curved surface follows it the shortest way, a great-circle arc on a sphere or a helix round a
// cylinder; every other line is straight. Kept here so the sheet can draw curves without the server.

import { nodeById } from "./formula.js";
import type { Formula, FormulaLine, FormulaObject, Position } from "./types.js";

export type Vec = [number, number, number];

/** How far a point may be from the surface it is on (as in the engine). */
export const TOLERANCE = 0.01;

export const vec = (p: Position): Vec => [p.x, p.y, p.z];
export const pos = (v: Vec): Position => ({ x: v[0], y: v[1], z: v[2] });
const sub = (a: Vec, b: Vec): Vec => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
const dot = (a: Vec, b: Vec): number => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const norm = (a: Vec): number => Math.sqrt(dot(a, a));
export const distance = (a: Vec, b: Vec): number => norm(sub(a, b));
/** A coordinate by index (0 = x). */
export const g = (v: Vec, k: number): number => v[k]!;

/** The axis index of a cylinder (0 = x) and the two across it. */
export function axes(o: FormulaObject): [number, number, number] {
  const a = o.shape === "cylinder" ? "xyz".indexOf(o.axis) : 2;
  return [a, (a + 1) % 3, (a + 2) % 3];
}

/** A curve from a to b: the point a fraction t along, its length, and how far it turns (radians). */
export interface Curve {
  at(a: Vec, b: Vec, t: number): Vec;
  length(a: Vec, b: Vec): number;
  turn(a: Vec, b: Vec): number;
}

export function arc(c: Vec): Curve {
  const unit = (p: Vec): Vec => { const d = sub(p, c), n = norm(d); return [d[0] / n, d[1] / n, d[2] / n]; };
  const angle = (a: Vec, b: Vec): number => Math.acos(Math.min(1, Math.max(-1, dot(unit(a), unit(b)))));
  return {
    at(a, b, t) {
      const ua = unit(a), ub = unit(b), w = angle(a, b);
      const ra = distance(a, c), rb = distance(b, c), r = ra + (rb - ra) * t;
      const wa = w < 1e-12 ? 1 - t : Math.sin((1 - t) * w) / Math.sin(w);
      const wb = w < 1e-12 ? t : Math.sin(t * w) / Math.sin(w);
      const d: Vec = [wa * ua[0] + wb * ub[0], wa * ua[1] + wb * ub[1], wa * ua[2] + wb * ub[2]];
      const n = norm(d);
      return [c[0] + (r * d[0]) / n, c[1] + (r * d[1]) / n, c[2] + (r * d[2]) / n];
    },
    length: (a, b) => (angle(a, b) * (distance(a, c) + distance(b, c))) / 2,
    turn: angle,
  };
}

export function helix(c: Vec, axis: number): Curve {
  const i = (axis + 1) % 3, j = (axis + 2) % 3;
  const cyl = (p: Vec): Vec => [Math.hypot(g(p, i) - g(c, i), g(p, j) - g(c, j)),
    Math.atan2(g(p, j) - g(c, j), g(p, i) - g(c, i)), g(p, axis) - g(c, axis)];
  const turnSigned = (a: Vec, b: Vec): number => {
    let d = cyl(b)[1] - cyl(a)[1];
    while (d > Math.PI) d -= 2 * Math.PI;
    while (d < -Math.PI) d += 2 * Math.PI;
    return d;
  };
  return {
    at(a, b, t) {
      const ca = cyl(a), cb = cyl(b);
      const r = ca[0] + (cb[0] - ca[0]) * t, th = ca[1] + turnSigned(a, b) * t, h = ca[2] + (cb[2] - ca[2]) * t;
      const p: Vec = [0, 0, 0];
      p[axis] = g(c, axis) + h;
      p[i] = g(c, i) + r * Math.cos(th);
      p[j] = g(c, j) + r * Math.sin(th);
      return p;
    },
    length(a, b) {
      const ca = cyl(a), cb = cyl(b);
      return Math.hypot(((ca[0] + cb[0]) / 2) * turnSigned(a, b), cb[2] - ca[2]);
    },
    turn: (a, b) => Math.abs(turnSigned(a, b)),
  };
}

/** The faces of an object a point is on: "sphere", "side", "end+", "end-", or "+x" … "-z" on a box. */
export function facesOf(o: FormulaObject, p: Vec): string[] {
  const d = sub(p, vec(o.position));
  const out: string[] = [];
  if (o.shape === "sphere") {
    if (Math.abs(norm(d) - o.radius) <= TOLERANCE) out.push("sphere");
  } else if (o.shape === "cylinder") {
    const [a, i, j] = axes(o);
    const h = g(d, a), rho = Math.hypot(g(d, i), g(d, j)), half = o.length / 2;
    if (Math.abs(rho - o.radius) <= TOLERANCE && Math.abs(h) <= half + TOLERANCE) out.push("side");
    if (Math.abs(h - half) <= TOLERANCE && rho <= o.radius + TOLERANCE) out.push("end+");
    if (Math.abs(h + half) <= TOLERANCE && rho <= o.radius + TOLERANCE) out.push("end-");
  } else {
    const half = [o.width / 2, o.height / 2, o.depth / 2];
    if (d.some((v, k) => Math.abs(v) > half[k]! + TOLERANCE)) return out;
    for (let k = 0; k < 3; k++) {
      if (Math.abs(d[k]! - half[k]!) <= TOLERANCE) out.push(`+${"xyz"[k]}`);
      if (Math.abs(d[k]! + half[k]!) <= TOLERANCE) out.push(`-${"xyz"[k]}`);
    }
  }
  return out;
}

export function objectById(f: Formula, id: string | undefined): FormulaObject | undefined {
  return id === undefined ? undefined : f.objects?.find((o) => o.id === id);
}

/** The curve a line follows, or null when it is straight (or does not fit its object; the server says why). */
export function curveOf(f: Formula, line: FormulaLine): Curve | null {
  const a = nodeById(f, line.from), b = nodeById(f, line.to);
  if (!a || !b || a.on === undefined || a.on !== b.on) return null;
  const o = objectById(f, a.on);
  if (!o) return null;
  const fb = facesOf(o, vec(b.position));
  const common = facesOf(o, vec(a.position)).filter((x) => fb.includes(x));
  if (common.includes("sphere")) return arc(vec(o.position));
  if (common.includes("side")) return helix(vec(o.position), axes(o)[0]);
  return null;
}

/** Points along a line, ends included: n + 1 evenly spaced (n defaults to about one a degree on a curve). */
export function linePoints(f: Formula, line: FormulaLine, n?: number): Vec[] {
  const a = nodeById(f, line.from), b = nodeById(f, line.to);
  if (!a || !b) return [];
  const pa = vec(a.position), pb = vec(b.position), curve = curveOf(f, line);
  const steps = n ?? (curve ? Math.max(1, Math.ceil((curve.turn(pa, pb) * 180) / Math.PI)) : 1);
  const out: Vec[] = [];
  for (let s = 0; s <= steps; s++) {
    const t = s / steps;
    out.push(curve ? curve.at(pa, pb, t) : [pa[0] + (pb[0] - pa[0]) * t, pa[1] + (pb[1] - pa[1]) * t, pa[2] + (pb[2] - pa[2]) * t]);
  }
  return out;
}

/** A line's length: straight, or along its surface. */
export function lineLength(f: Formula, line: FormulaLine): number {
  const a = nodeById(f, line.from), b = nodeById(f, line.to);
  if (!a || !b) return NaN;
  const pa = vec(a.position), pb = vec(b.position), curve = curveOf(f, line);
  return curve ? curve.length(pa, pb) : distance(pa, pb);
}
