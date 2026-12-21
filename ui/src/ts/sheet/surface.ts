// How the sheet flattens the formula. The top-down view shows the board from above. An object's view
// unfolds its surface: a box as a cross-shaped net, a cylinder as its unrolled side with its ends as
// discs, a sphere as a map (longitude across, latitude up). Lines on the unfolded side of a cylinder are
// straight; on a sphere's map they bend.

import { axes, facesOf, g, objectById, pos, vec, type Vec } from "../geometry.js";
import { state } from "../state.js";
import type { BoxObject, CylinderObject, FormulaObject, Position, SphereObject } from "../types.js";

export type Flat = [number, number];

/** Outline pieces in flat coordinates. */
export type Outline =
  | { kind: "rect"; x: number; y: number; w: number; h: number }
  | { kind: "circle"; cx: number; cy: number; r: number }
  | { kind: "seam"; x1: number; y1: number; x2: number; y2: number };

export interface Projection {
  /** The object shown, or undefined for the top-down view. */
  object?: FormulaObject;
  /** Where a point is drawn; prefer names faces to try first. Null when the point is not in this view. */
  flat(p: Vec, prefer?: string[]): Flat | null;
  /** The point at (u, v) and the object it is on; null off the surface. keepZ: the top-down view keeps a height. */
  space(u: number, v: number, keepZ?: number): { position: Position; on?: string } | null;
  outline(): Outline[];
  /** Flat distance beyond which two neighbouring samples are on either side of a seam. */
  seamJump: number;
}

const topDown: Projection = {
  flat: (p) => [p[0], p[1]],
  space: (u, v, keepZ) => ({ position: { x: u, y: v, z: keepZ ?? 0 } }),
  outline: () => (state.formula.objects ?? []).map(footprint),
  seamJump: Infinity,
};

/** An object seen from above. */
function footprint(o: FormulaObject): Outline {
  const { x, y } = o.position;
  if (o.shape === "box") return { kind: "rect", x: x - o.width / 2, y: y - o.height / 2, w: o.width, h: o.height };
  if (o.shape === "sphere" || o.axis === "z") return { kind: "circle", cx: x, cy: y, r: o.radius };
  const [hx, hy] = o.axis === "x" ? [o.length / 2, o.radius] : [o.radius, o.length / 2];
  return { kind: "rect", x: x - hx, y: y - hy, w: 2 * hx, h: 2 * hy };
}

/** The box's net: top (+z) in the middle, the four sides round it, the bottom (-z) below the +y side. */
function boxNet(o: BoxObject): Projection {
  const c = vec(o.position), hx = o.width / 2, hy = o.height / 2, hz = o.depth / 2;
  const order = ["+z", "+y", "-y", "+x", "-x", "-z"];
  const place = (face: string, d: Vec): Flat => {
    const [dx, dy, dz] = d;
    switch (face) {
      case "+z": return [dx, dy];
      case "+y": return [dx, hy + (hz - dz)];
      case "-y": return [dx, -hy - (hz - dz)];
      case "+x": return [hx + (hz - dz), dy];
      case "-x": return [-hx - (hz - dz), dy];
      default: return [dx, hy + 2 * hz + (hy - dy)];
    }
  };
  return {
    object: o,
    flat(p, prefer = []) {
      const faces = facesOf(o, p);
      const d: Vec = [p[0] - c[0], p[1] - c[1], p[2] - c[2]];
      const half: Vec = [hx, hy, hz];
      const gap = (f: string): number => { const k = "xyz".indexOf(f[1]!); return Math.abs(Math.abs(g(d, k)) - g(half, k)); };
      const nearest = [...order].sort((a, b) => gap(a) - gap(b));
      const face = [...prefer, ...nearest].find((f) => faces.includes(f));
      if (!face) return null;
      const [u, v] = place(face, d);
      return [c[0] + u, c[1] + v];
    },
    space(u, v) {
      const du = u - c[0], dv = v - c[1];
      let d: Vec | null = null;
      if (Math.abs(du) <= hx && Math.abs(dv) <= hy) d = [du, dv, hz];
      else if (Math.abs(du) <= hx && dv >= hy && dv <= hy + 2 * hz) d = [du, hy, hz - (dv - hy)];
      else if (Math.abs(du) <= hx && dv <= -hy && dv >= -hy - 2 * hz) d = [du, -hy, hz - (-hy - dv)];
      else if (Math.abs(dv) <= hy && du >= hx && du <= hx + 2 * hz) d = [hx, dv, hz - (du - hx)];
      else if (Math.abs(dv) <= hy && du <= -hx && du >= -hx - 2 * hz) d = [-hx, dv, hz - (-hx - du)];
      else if (Math.abs(du) <= hx && dv >= hy + 2 * hz && dv <= 3 * hy + 2 * hz) d = [du, hy - (dv - hy - 2 * hz), -hz];
      return d ? { position: pos([c[0] + d[0], c[1] + d[1], c[2] + d[2]]), on: o.id } : null;
    },
    outline: () => [
      { kind: "rect", x: c[0] - hx, y: c[1] - hy, w: 2 * hx, h: 2 * hy },
      { kind: "rect", x: c[0] - hx, y: c[1] + hy, w: 2 * hx, h: 2 * hz },
      { kind: "rect", x: c[0] - hx, y: c[1] - hy - 2 * hz, w: 2 * hx, h: 2 * hz },
      { kind: "rect", x: c[0] + hx, y: c[1] - hy, w: 2 * hz, h: 2 * hy },
      { kind: "rect", x: c[0] - hx - 2 * hz, y: c[1] - hy, w: 2 * hz, h: 2 * hy },
      { kind: "rect", x: c[0] - hx, y: c[1] + hy + 2 * hz, w: 2 * hx, h: 2 * hy },
    ],
    seamJump: Infinity,
  };
}

/**
 * The cylinder's side unrolled: along the axis across, round it down, with the line facing the second
 * axis's positive side (+z for a staff along x) in the middle and the seam behind. The ends are discs.
 */
function cylinderUnrolled(o: CylinderObject): Projection {
  const c = vec(o.position), [a, i, j] = axes(o), R = o.radius, half = o.length / 2;
  const cu = g(c, a), cv = g(c, i);
  const wrap = (x: number): number => Math.atan2(Math.sin(x), Math.cos(x));
  const point = (h: number, rho: number, theta: number): Vec => {
    const p: Vec = [0, 0, 0];
    p[a] = g(c, a) + h;
    p[i] = g(c, i) + rho * Math.cos(theta);
    p[j] = g(c, j) + rho * Math.sin(theta);
    return p;
  };
  return {
    object: o,
    flat(p, prefer = []) {
      const faces = facesOf(o, p);
      const h = g(p, a) - g(c, a), du = g(p, i) - g(c, i), dv = g(p, j) - g(c, j);
      const sideGap = Math.abs(Math.hypot(du, dv) - R), endGap = Math.abs(Math.abs(h) - half);
      const nearest = sideGap <= endGap ? ["side", "end+", "end-"] : ["end+", "end-", "side"];
      const face = [...prefer, ...nearest].find((f) => faces.includes(f));
      if (!face) return null;
      const phi = wrap(Math.atan2(dv, du) - Math.PI / 2), rho = Math.hypot(du, dv);
      if (face === "side") return [cu + h, cv - R * phi];
      if (face === "end+") return [cu + half + R - rho * Math.cos(phi), cv - rho * Math.sin(phi)];
      return [cu - half - R + rho * Math.cos(phi), cv - rho * Math.sin(phi)];
    },
    space(u, v) {
      const du = u - cu, dv = v - cv;
      if (Math.abs(du) <= half && Math.abs(dv) <= Math.PI * R) {
        return { position: pos(point(du, R, -dv / R + Math.PI / 2)), on: o.id };
      }
      for (const [end, x] of [[1, half + R - du], [-1, du + half + R]] as const) {
        const rho = Math.hypot(x, dv);
        if (rho <= R) {
          return { position: pos(point(end * half, rho, Math.atan2(-dv, x) + Math.PI / 2)), on: o.id };
        }
      }
      return null;
    },
    outline: () => [
      { kind: "rect", x: cu - half, y: cv - Math.PI * R, w: 2 * half, h: 2 * Math.PI * R },
      { kind: "seam", x1: cu - half, y1: cv - Math.PI * R, x2: cu + half, y2: cv - Math.PI * R },
      { kind: "seam", x1: cu - half, y1: cv + Math.PI * R, x2: cu + half, y2: cv + Math.PI * R },
      { kind: "circle", cx: cu + half + R, cy: cv, r: R },
      { kind: "circle", cx: cu - half - R, cy: cv, r: R },
    ],
    seamJump: Math.PI * R,
  };
}

/** The sphere as a map: longitude (from +x towards +y) across, latitude (towards +z) up. */
function sphereMap(o: SphereObject): Projection {
  const c = vec(o.position), R = o.radius;
  return {
    object: o,
    flat(p) {
      if (!facesOf(o, p).length) return null;
      const d: Vec = [p[0] - c[0], p[1] - c[1], p[2] - c[2]];
      const lat = Math.asin(Math.max(-1, Math.min(1, d[2] / Math.hypot(...d))));
      return [c[0] + R * Math.atan2(d[1], d[0]), c[1] - R * lat];
    },
    space(u, v) {
      const lon = (u - c[0]) / R, lat = -(v - c[1]) / R;
      if (Math.abs(lon) > Math.PI || Math.abs(lat) > Math.PI / 2) return null;
      return {
        position: pos([c[0] + R * Math.cos(lat) * Math.cos(lon), c[1] + R * Math.cos(lat) * Math.sin(lon), c[2] + R * Math.sin(lat)]),
        on: o.id,
      };
    },
    outline: () => [
      { kind: "rect", x: c[0] - Math.PI * R, y: c[1] - (Math.PI / 2) * R, w: 2 * Math.PI * R, h: Math.PI * R },
      { kind: "seam", x1: c[0] - Math.PI * R, y1: c[1] - (Math.PI / 2) * R, x2: c[0] - Math.PI * R, y2: c[1] + (Math.PI / 2) * R },
      { kind: "seam", x1: c[0] + Math.PI * R, y1: c[1] - (Math.PI / 2) * R, x2: c[0] + Math.PI * R, y2: c[1] + (Math.PI / 2) * R },
    ],
    seamJump: Math.PI * R,
  };
}

/** The projection for the current view (top-down when the chosen object is gone). */
export function projection(): Projection {
  return projectionFor(objectById(state.formula, state.surface ?? undefined));
}

/** The view of one object's unfolded surface, or the top-down view. */
export function projectionFor(o: FormulaObject | undefined): Projection {
  if (!o) return topDown;
  if (o.shape === "box") return boxNet(o);
  if (o.shape === "cylinder") return cylinderUnrolled(o);
  return sphereMap(o);
}

/** What the view picker calls an object's view. */
export function viewName(o: FormulaObject): string {
  const how = o.shape === "box" ? "net" : o.shape === "cylinder" ? "unrolled" : "map";
  return `${o.id}: ${how}`;
}
