// Moving about on a stone's surface, so carvings can be laid on it without stretching: a step to the
// side of a groove, or across a glyph's circle, follows the surface and folds over its edges.
// Everything here works in the viewer's own frame (see artifact.ts), where y is already mirrored.

import { axes, facesOf, g, vec, type Vec } from "../geometry.js";
import type { FormulaObject } from "../types.js";

export const add = (a: Vec, b: Vec, k = 1): Vec => [a[0] + b[0] * k, a[1] + b[1] * k, a[2] + b[2] * k];
export const dot = (a: Vec, b: Vec): number => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
export const cross = (a: Vec, b: Vec): Vec =>
  [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
export const unit = (v: Vec): Vec => {
  const n = Math.hypot(...v) || 1;
  return [v[0] / n, v[1] / n, v[2] / n];
};
/** v without its part along the unit vector n. */
export const across = (v: Vec, n: Vec): Vec => add(v, n, -dot(v, n));

/** A point of a surface and the way out of the stone there. */
export interface Spot { p: Vec; n: Vec }

const along = (k: number, sign: number): Vec => {
  const v: Vec = [0, 0, 0];
  v[k] = sign;
  return v;
};

/** The outward normal of one face of o at p. */
export function faceNormal(o: FormulaObject, face: string, p: Vec): Vec {
  const d = add(p, vec(o.position), -1);
  if (face === "sphere") return unit(d);
  if (face === "side") return unit(across(d, along(axes(o)[0], 1)));
  if (face.startsWith("end")) return along(axes(o)[0], face === "end+" ? 1 : -1);
  return along("xyz".indexOf(face[1]!), face[0] === "+" ? 1 : -1);
}

/** The faces p is on, or the sphere's or a side's own when rounding has put it on none. */
export function facesAt(o: FormulaObject, p: Vec): string[] {
  const faces = facesOf(o, p);
  return faces.length ? faces : [o.shape === "sphere" ? "sphere" : o.shape === "cylinder" ? "side" : "+z"];
}

/** The point reached from p, on the given face, by going d (along the surface, |d| far). */
export function walk(o: FormulaObject, face: string, p: Vec, d: Vec): Spot {
  const c = vec(o.position), n = faceNormal(o, face, p);
  if (o.shape === "sphere") {
    const len = Math.hypot(...d), t = unit(d), a = len / o.radius;
    const out = unit(add([n[0] * Math.cos(a), n[1] * Math.cos(a), n[2] * Math.cos(a)], t, Math.sin(a)));
    return { p: add(c, out, o.radius), n: out };
  }
  if (o.shape === "cylinder") {
    const [ax] = axes(o), axis = along(ax, 1), half = o.length / 2;
    if (face === "side") {
      const round = cross(axis, n), a = dot(d, round) / o.radius;
      const out = add([n[0] * Math.cos(a), n[1] * Math.cos(a), n[2] * Math.cos(a)], round, Math.sin(a));
      const h = g(p, ax) - g(c, ax) + dot(d, axis), over = Math.abs(h) - half;
      if (over <= 0) return { p: add(add(c, out, o.radius), axis, h), n: out };
      const end = Math.sign(h);   // over the rim, on to the flat end
      return { p: add(add(c, out, Math.max(0, o.radius - over)), axis, end * half), n: along(ax, end) };
    }
    const q = add(p, d), r = across(add(q, c, -1), axis), rho = Math.hypot(...r), end = face === "end+" ? 1 : -1;
    if (rho <= o.radius) return { p: q, n };
    const out = unit(r);   // over the rim, on to the side
    return { p: add(add(c, out, o.radius), axis, end * Math.max(-half, half - (rho - o.radius))), n: out };
  }
  const half = [o.width / 2, o.height / 2, o.depth / 2], k = "xyz".indexOf(face[1]!);
  let q = add(p, d), out = n;
  for (let j = 0; j < 3; j++) {
    const e = g(q, j) - g(c, j), over = Math.abs(e) - half[j]!;
    if (j === k || over <= 1e-9) continue;
    // Over an edge, on to the next face (and no further than its far side).
    q = [...q];
    q[j] = g(c, j) + Math.sign(e) * half[j]!;
    q[k] = g(q, k) - g(n, k) * Math.min(over, 2 * half[k]!);
    out = along(j, Math.sign(e));
  }
  return { p: q, n: out };
}

/**
 * A flat patch laid on the surface round p: at(a, b) is the spot a to the right and b up from p, as seen
 * looking at the stone. A patch on an edge folds along it, half on each face. fold is the angle, in the
 * patch, of the edge (0 where there is none).
 */
export interface Patch { fold: number; at(a: number, b: number): Spot }

export function patchOn(o: FormulaObject, p: Vec): Patch {
  const faces = facesAt(o, p), n1 = faceNormal(o, faces[0]!, p);
  const n2 = faces.length > 1 ? faceNormal(o, faces[1]!, p) : n1;
  const mid = unit(add(n1, n2));
  // Letters stand upright on a wall, and on a flat top read from the front, like the workbench's sheet.
  const up = unit(across(Math.abs(mid[2]) > 0.95 ? [0, 1, 0] : [0, 0, 1], mid)), right = cross(up, mid);
  if (faces.length < 2) {
    return { fold: 0, at: (a, b) => walk(o, faces[0]!, p, add([right[0] * a, right[1] * a, right[2] * a], up, b)) };
  }
  const edge = unit(cross(n1, n2)), over = cross(edge, mid);   // over: across the edge, along the patch
  const first = dot(over, n2) < 0 ? 1 : -1;                    // the side of the edge that is on face 1
  return {
    fold: Math.atan2(dot(edge, up), dot(edge, right)),
    at(a, b) {
      const flat = add([right[0] * a, right[1] * a, right[2] * a], up, b);
      const e = dot(flat, edge), x = dot(flat, over);
      const [face, down] = x * first >= 0 ? [faces[0]!, n2] : [faces[1]!, n1];
      return walk(o, face, p, add([edge[0] * e, edge[1] * e, edge[2] * e], down, -Math.abs(x)));
    },
  };
}
