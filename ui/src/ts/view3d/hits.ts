// Where a ray from the eye meets the board, worked out exactly (not from the drawn meshes, whose
// facets would put points off the true surface), and the point snapped as the object's own view snaps.
// Board coordinates throughout; the scene's mirroring is undone by the caller.

import { axes, facesOf, g, vec, type Vec } from "../geometry.js";
import type { Spot } from "../sheet/interaction.js";
import { projectionFor } from "../sheet/surface.js";
import type { FormulaObject } from "../types.js";

export interface Ray {
  origin: Vec;
  dir: Vec;
}

const at = (r: Ray, t: number): Vec => [r.origin[0] + r.dir[0] * t, r.origin[1] + r.dir[1] * t, r.origin[2] + r.dir[2] * t];

/** The nearest t > 0 where the ray meets o's surface, or null. */
export function hitObject(r: Ray, o: FormulaObject): number | null {
  const c = vec(o.position), s: Vec = [r.origin[0] - c[0], r.origin[1] - c[1], r.origin[2] - c[2]], d = r.dir;
  let best: number | null = null;
  const keep = (t: number, ok: (p: Vec) => boolean): void => {
    if (t > 1e-9 && (best === null || t < best) && ok(at(r, t))) best = t;
  };
  /** Both roots of |s + t d|² = radius² over the axes ks. */
  const round = (ks: number[], radius: number, ok: (p: Vec) => boolean): void => {
    let aa = 0, bb = 0, cc = -radius * radius;
    for (const k of ks) {
      aa += g(d, k) ** 2;
      bb += 2 * g(d, k) * g(s, k);
      cc += g(s, k) ** 2;
    }
    const disc = bb * bb - 4 * aa * cc;
    if (aa < 1e-12 || disc < 0) return;
    for (const sign of [-1, 1]) keep((-bb + sign * Math.sqrt(disc)) / (2 * aa), ok);
  };
  /** The plane where axis k is at offset h from the centre. */
  const plane = (k: number, h: number, ok: (p: Vec) => boolean): void => {
    if (Math.abs(g(d, k)) > 1e-12) keep((h - g(s, k)) / g(d, k), ok);
  };
  if (o.shape === "sphere") {
    round([0, 1, 2], o.radius, () => true);
  } else if (o.shape === "cylinder") {
    const [a, i, j] = axes(o), half = o.length / 2;
    round([i, j], o.radius, (p) => Math.abs(g(p, a) - g(c, a)) <= half);
    for (const h of [half, -half]) {
      plane(a, h, (p) => Math.hypot(g(p, i) - g(c, i), g(p, j) - g(c, j)) <= o.radius);
    }
  } else {
    const half = [o.width / 2, o.height / 2, o.depth / 2];
    for (let k = 0; k < 3; k++) {
      for (const h of [half[k]!, -half[k]!]) {
        plane(k, h, (p) => [0, 1, 2].every((m) => m === k || Math.abs(g(p, m) - g(c, m)) <= half[m]! + 1e-9));
      }
    }
  }
  return best;
}

/** The nearest t > 0 where the ray meets the level plane at height z, or null. */
export function hitLevel(r: Ray, z: number): number | null {
  if (Math.abs(r.dir[2]) < 1e-12) return null;
  const t = (z - r.origin[2]) / r.dir[2];
  return t > 1e-9 ? t : null;
}

/** p snapped as o's own view snaps it (or not at all, if snapping would push it off o's surface). */
function snapOn(o: FormulaObject, p: Vec, snap: (v: number) => number): Spot {
  const view = projectionFor(o), flat = view.flat(p, facesOf(o, p));
  const snapped = flat ? view.space(snap(flat[0]), snap(flat[1])) : null;
  return snapped ?? { position: { x: p[0], y: p[1], z: p[2] }, on: o.id };
}

/**
 * Where a click lands: on the nearest object the ray meets, else on the sheet (z = 0). Null when it
 * meets neither (looking up into the sky).
 */
export function spotUnder(r: Ray, objects: FormulaObject[], snap: (v: number) => number): Spot | null {
  let nearest: { t: number; o: FormulaObject } | null = null;
  for (const o of objects) {
    const t = hitObject(r, o);
    if (t !== null && (nearest === null || t < nearest.t)) nearest = { t, o };
  }
  if (nearest) return snapOn(nearest.o, at(r, nearest.t), snap);
  const t = hitLevel(r, 0);
  if (t === null) return null;
  const p = at(r, t);
  return { position: { x: snap(p[0]), y: snap(p[1]), z: 0 } };
}

/**
 * Where a dragged point goes: along the surface of its own object (null when the ray misses it), or,
 * for a point not on an object, across the level plane at its own height.
 */
export function dragSpot(r: Ray, own: FormulaObject | undefined, z: number, snap: (v: number) => number): Spot | null {
  if (own) {
    const t = hitObject(r, own);
    return t === null ? null : snapOn(own, at(r, t), snap);
  }
  const t = hitLevel(r, z);
  if (t === null) return null;
  const p = at(r, t);
  return { position: { x: snap(p[0]), y: snap(p[1]), z } };
}
