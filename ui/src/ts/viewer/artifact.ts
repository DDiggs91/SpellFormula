// Builds a formula as a carved artifact (docs/presentation-guide.md): its objects in slate, its lines as
// thin grooves and its points as marks, each exactly where the JSON puts it. Parts on no stone are
// threads of light.
//
// The whole formula is first mirrored in y, so that from above it matches the workbench's sheet, where y
// grows down the screen. Everything after that works in the mirrored frame.

import * as THREE from "../../vendor/three/three.module.js";
import { nodeById } from "../formula.js";
import { distance, facesOf, linePoints, objectById, vec, type Vec } from "../geometry.js";
import type { Formula, FormulaLine, FormulaNode, FormulaObject, GlyphInfo, Report } from "../types.js";
import { type Cut, cutMaterial, type End, floatingMaterial, type Light, stoneMaterial, threadMaterial, type Width } from "./carve.js";
import { glow, noteCents, pitchColor } from "./color.js";
import { add, cross, dot, faceNormal, patchOn, type Spot, unit, walk } from "./surface.js";

/** Half a groove's width at most, a glyph circle's radius at size 1, and the other marks' radii. */
const GROOVE = 0.032;
/** How far a lit cut's light reaches over the stone beside it, at most. */
const SPILL = 0.3;
const GLYPH = 0.27;
const BATTERY = 0.18;
const JOINT = 0.085;
/** How far carvings are lifted off the stone, so the two never flicker through each other. */
const LIFT = 0.003;
/** The slab for a formula with no objects: its margin round the points, and its thickness. */
const MARGIN = 1;
const SLAB = 0.45;

const DARK: Light = { color: [0, 0, 0], glow: 0 };
const v3 = (p: Vec): THREE.Vector3 => new THREE.Vector3(...p);

function mirrored(f: Formula): Formula {
  const flip = <T extends { position: { x: number; y: number; z: number } }>(x: T): T =>
    ({ ...x, position: { ...x.position, y: -x.position.y } });
  return { ...f, nodes: f.nodes.map(flip), objects: (f.objects ?? []).map(flip) };
}

/** A formula with no objects, carved into a slab cut to fit it: the points at its commonest height. */
function onSlab(f: Formula): Formula {
  if (f.objects?.length || !f.nodes.length) return f;
  const heights = new Map<number, number>();
  for (const n of f.nodes) heights.set(n.position.z, (heights.get(n.position.z) ?? 0) + 1);
  const top = [...heights].reduce((a, b) => (b[1] > a[1] ? b : a))[0];
  const xs = f.nodes.map((n) => n.position.x), ys = f.nodes.map((n) => n.position.y);
  const x0 = Math.min(...xs), x1 = Math.max(...xs), y0 = Math.min(...ys), y1 = Math.max(...ys);
  const slab: FormulaObject = {
    id: "slab", shape: "box", position: { x: (x0 + x1) / 2, y: (y0 + y1) / 2, z: top - SLAB / 2 },
    width: x1 - x0 + 2 * MARGIN, height: y1 - y0 + 2 * MARGIN, depth: SLAB,
  };
  return { ...f, objects: [slab], nodes: f.nodes.map((n) => (n.position.z === top ? { ...n, on: slab.id } : n)) };
}

function stone(o: FormulaObject, material: THREE.Material): THREE.Mesh {
  const geometry = o.shape === "box" ? new THREE.BoxGeometry(o.width, o.height, o.depth)
    : o.shape === "sphere" ? new THREE.SphereGeometry(o.radius, 192, 128)
    : new THREE.CylinderGeometry(o.radius, o.radius, o.length, 256, 1);
  const mesh = new THREE.Mesh(geometry, material);
  if (o.shape === "cylinder" && o.axis === "x") mesh.rotation.z = Math.PI / 2;   // Three's runs along y
  if (o.shape === "cylinder" && o.axis === "z") mesh.rotation.x = Math.PI / 2;
  mesh.position.copy(v3(vec(o.position)));
  mesh.castShadow = mesh.receiveShadow = true;
  return mesh;
}

/** A sheet of rows × columns of spots, with each spot's place on the carving. */
function sheet(rows: { spot: Spot; ab: [number, number] }[][], material: THREE.Material): THREE.Mesh {
  const position: number[] = [], ab: number[] = [], index: number[] = [];
  const columns = rows[0]?.length ?? 0;
  for (const row of rows) {
    for (const { spot, ab: at } of row) {
      position.push(...add(spot.p, spot.n, LIFT));
      ab.push(...at);
    }
  }
  for (let r = 0; r + 1 < rows.length; r++) {
    for (let c = 0; c + 1 < columns; c++) {
      const i = r * columns + c;
      index.push(i, i + columns, i + 1, i + 1, i + columns, i + columns + 1);
    }
  }
  const geometry = new THREE.BufferGeometry();
  geometry.setAttribute("position", new THREE.Float32BufferAttribute(position, 3));
  geometry.setAttribute("ab", new THREE.Float32BufferAttribute(ab, 2));
  geometry.setIndex(index);
  return new THREE.Mesh(geometry, material);
}

/** The face a line runs along when both its ends are on one stone, or null for a thread. */
function faceOf(f: Formula, line: FormulaLine): { o: FormulaObject; face: string } | null {
  const a = nodeById(f, line.from), b = nodeById(f, line.to);
  const o = a && b && a.on === b.on ? objectById(f, a.on) : undefined;
  if (!a || !b || !o) return null;
  const fb = facesOf(o, vec(b.position)), common = facesOf(o, vec(a.position)).filter((x) => fb.includes(x));
  // Between two points on a rim a line follows the side, not the flat end (as in geometry.curveOf).
  const face = common.find((x) => x === "side") ?? common[0];
  return face === undefined ? null : { o, face };
}

/** The part of a path from `from` to `length - to` along it, in even steps of about 0.05. */
function trimmed(points: Vec[], from: number, to: number): { points: Vec[]; length: number } | null {
  const at = [0];
  for (let i = 1; i < points.length; i++) at.push(at[i - 1]! + distance(points[i - 1]!, points[i]!));
  const length = at[at.length - 1]! - from - to;
  if (length <= 1e-3) return null;
  const steps = Math.max(1, Math.ceil(length / 0.05)), out: Vec[] = [];
  for (let s = 0, i = 1; s <= steps; s++) {
    const d = from + (length * s) / steps;
    while (i < points.length - 1 && at[i]! < d) i++;
    const p = points[i - 1]!, q = points[i]!, t = (d - at[i - 1]!) / (at[i]! - at[i - 1]! || 1);
    out.push(add(p, add(q, p, -1), t));
  }
  return { points: out, length };
}

/** A groove along points on one face, with room round it for the light it spills. */
function groove(o: FormulaObject, face: string, points: Vec[], length: number, width: Width, light: Light): THREE.Mesh {
  const reach = width.half + width.spill, sides = 14, pad = 6, last = points.length - 1;
  const row = (p: Vec, way: Vec, along: number): { spot: Spot; ab: [number, number] }[] => {
    const side = unit(cross(faceNormal(o, face, p), way));
    return Array.from({ length: sides + 1 }, (_, k) => {
      const s = (reach * (2 * k - sides)) / sides;
      return { spot: walk(o, face, p, [side[0] * s, side[1] * s, side[2] * s]), ab: [along, s] };
    });
  };
  // Past each end, carry straight on over the surface.
  const beyond = (p: Vec, way: Vec, sign: number, from: number, k: number) => {
    const d = (reach * k) / pad, side = unit(cross(faceNormal(o, face, p), way));
    return Array.from({ length: sides + 1 }, (_, j) => {
      const s = (reach * (2 * j - sides)) / sides;
      return { spot: walk(o, face, p, add([side[0] * s, side[1] * s, side[2] * s], way, sign * d)), ab: [from + sign * d, s] as [number, number] };
    });
  };
  const way = (i: number): Vec => unit(add(points[Math.min(last, i + 1)]!, points[Math.max(0, i - 1)]!, -1));
  const rows = [];
  for (let k = pad; k > 0; k--) rows.push(beyond(points[0]!, way(0), -1, 0, k));
  points.forEach((p, i) => rows.push(row(p, way(i), (length * i) / last)));
  for (let k = 1; k <= pad; k++) rows.push(beyond(points[last]!, way(last), 1, length, k));
  return sheet(rows, cutMaterial({ kind: "groove", length }, width, light));
}

/** A round sheet of the given reach: at(a, b) places it, and fold turns it so an edge lies between sectors. */
function round(at: (a: number, b: number) => Spot, fold: number, reach: number, material: THREE.Material): THREE.Mesh {
  // One that hangs over an edge needs finer steps, or it cuts the corner and is lost in the stone.
  const middle = at(0, 0).n, turns = Array.from({ length: 32 }, (_, k) => (k * Math.PI) / 16)
    .some((t) => dot(at(reach * Math.cos(t), reach * Math.sin(t)).n, middle) < 0.1);
  const rings = turns ? 90 : 18, sectors = turns ? 256 : 64, rows = [];
  for (let s = 0; s <= sectors; s++) {
    const t = fold + (2 * Math.PI * s) / sectors, row = [];
    for (let r = rings; r >= 0; r--) {
      const a = ((reach * r) / rings) * Math.cos(t), b = ((reach * r) / rings) * Math.sin(t);
      row.push({ spot: at(a, b), ab: [a, b] as [number, number] });
    }
    rows.push(row);
  }
  return sheet(rows, material);
}

function thread(a: End, b: End, width: Width, light: Light): THREE.Mesh {
  const geometry = new THREE.BufferGeometry();
  // The shader places the corners, so that the ribbon always faces the eye.
  geometry.setAttribute("position", new THREE.Float32BufferAttribute(new Float32Array(12), 3));
  geometry.setAttribute("ab", new THREE.Float32BufferAttribute([0, -1, 1, -1, 0, 1, 1, 1], 2));
  geometry.setIndex([0, 1, 2, 2, 1, 3]);
  const material = threadMaterial(a, b, width, light);
  material.side = THREE.DoubleSide;
  const mesh = new THREE.Mesh(geometry, material);
  mesh.frustumCulled = false;
  return mesh;
}

/** The two fields an artifact is lit by (see carve.ts). */
export interface Fields { cuts: THREE.Texture; air: THREE.Texture }

export interface Artifact {
  /** The stones, to be shown. */
  stones: THREE.Group;
  /** What is cut into them, and what floats off them, each with the stones in front to hide it: drawn into the fields. */
  cuts: THREE.Group;
  air: THREE.Group;
  /** Everything's extent. */
  box: THREE.Box3;
}

/** The artifact for a formula. Without a report (the simulation refused it) nothing in it can light up. */
export function buildArtifact(formula: Formula, report: Report | null, glyphs: GlyphInfo[], fields: Fields): Artifact {
  const f = onSlab(mirrored(formula)), stones = new THREE.Group(), cuts = new THREE.Group(), air = new THREE.Group();
  const pieces = new Map((report?.pieces ?? []).map((p) => [p.index, p]));
  const sounding = (piece: number | undefined): Light => {
    const p = piece === undefined ? undefined : pieces.get(piece);
    return !p || p.silent || p.cents === null ? DARK : { color: pitchColor(p.cents), glow: glow(p.loudness) };
  };
  const pieceOf = new Map<string, number>(), shortest = new Map<string, number>(), lengths: number[] = [];
  const paths = f.lines.map((line, i) => {
    const on = faceOf(f, line), points = on ? linePoints(f, line) : linePoints(f, line, 1);
    const length = points.reduce((sum, p, k) => (k ? sum + distance(points[k - 1]!, p) : 0), 0);
    lengths.push(length);
    for (const id of [line.from, line.to]) {
      shortest.set(id, Math.min(shortest.get(id) ?? Infinity, length));
      const piece = report?.lines[i]?.piece;
      if (piece !== undefined) pieceOf.set(id, piece);
    }
    return { line, on, points, length };
  });
  // A crowded formula gets finer grooves and closer light, so that neighbors stay apart.
  lengths.sort((a, b) => a - b);
  const short = lengths[Math.floor(lengths.length / 10)] ?? 1;
  const width: Width = { half: Math.min(GROOVE, 0.09 * short), spill: Math.min(SPILL, 0.5 * short) };

  const slate = stoneMaterial(fields.cuts, width.half), hiding = new THREE.MeshBasicMaterial({ colorWrite: false });
  for (const o of f.objects ?? []) {
    stones.add(stone(o, slate));
    for (const group of [cuts, air]) {
      const wall = stone(o, hiding);
      wall.renderOrder = -1;
      group.add(wall);
    }
  }

  const radius = (n: FormulaNode): number => {
    if (n.kind === "glyph") return GLYPH * Math.sqrt(n.size);
    if (n.kind === "output") return 0;
    return Math.min(n.kind === "battery" ? BATTERY : JOINT, 0.3 * (shortest.get(n.id) ?? 1));
  };

  /** Points a thread comes to. */
  const rising = new Set<string>();
  paths.forEach(({ line, on, points }, i) => {
    const a = nodeById(f, line.from), b = nodeById(f, line.to);
    if (!a || !b) return;
    const light = sounding(report?.lines[i]?.piece);
    if (on) {
      // A groove runs into the middle of a circle's own groove, and the two merge.
      const stop = (n: FormulaNode): number => (radius(n) ? radius(n) + width.half / 2 : 0);
      const part = trimmed(points, stop(a), stop(b));
      if (part) cuts.add(groove(on.o, on.face, part.points, part.length, width, light));
    } else {
      const end = (n: FormulaNode): End => ({ p: vec(n.position), radius: objectById(f, n.on) ? 0 : radius(n) });
      air.add(thread(end(a), end(b), width, light));
      rising.add(a.id).add(b.id);
    }
  });

  for (const n of f.nodes) {
    if (n.kind === "output") continue;   // the groove simply ends
    const r = radius(n), path = sounding(pieceOf.get(n.id)), info = n.kind === "glyph" ? glyphs.find((g) => g.id === n.glyph) : undefined;
    const cut: Cut = n.kind === "glyph" ? { kind: "glyph", radius: r, letter: n.glyph }
      // On a stone, a joint a thread rises from is a filled socket: the thread stands in its light.
      : { kind: n.kind === "battery" || (rising.has(n.id) && n.on !== undefined) ? "disc" : "ring", radius: r };
    // A glyph shows its own note, so one its path doesn't suit stands out.
    const light = info ? { color: pitchColor(noteCents(info.note)), glow: path.glow } : path;
    const own: Width = { half: Math.min(width.half, r * (n.kind === "glyph" ? 0.09 : 0.3)), spill: width.spill }, reach = r + own.half + own.spill, o = objectById(f, n.on), p = vec(n.position);
    if (o) {
      const patch = patchOn(o, p);
      cuts.add(round((a, b) => patch.at(a, b), patch.fold, reach, cutMaterial(cut, own, light)));
    } else {
      const mark = round((a, b) => ({ p: [a, b, 0], n: [0, 0, 0] }), 0, reach, floatingMaterial(cut, own, light));
      mark.position.copy(v3(p));
      air.add(mark);
    }
  }
  const box = new THREE.Box3().setFromObject(stones);
  for (const n of f.nodes) box.expandByPoint(v3(vec(n.position)));
  return { stones, cuts, air, box };
}

/** Frees what an artifact holds on the graphics card (letters are kept for the next one). */
export function disposeArtifact(a: Artifact): void {
  for (const group of [a.stones, a.cuts, a.air]) {
    group.traverse((x) => {
      if (!(x instanceof THREE.Mesh)) return;
      x.geometry.dispose();
      for (const m of [x.material].flat()) (m as THREE.Material).dispose();
    });
  }
}
