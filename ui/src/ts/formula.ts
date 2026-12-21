// Editing a formula document (schema/formula.schema.json). Pure functions on the document.

import { bendPoints, objectById, pos, vec } from "./geometry.js";
import type { Formula, FormulaNode, GlyphType, Position } from "./types.js";

export const SCHEMA_VERSION = 1;

/** A new formula: just a battery at the origin. */
export function emptyFormula(): Formula {
  return {
    schemaVersion: SCHEMA_VERSION,
    nodes: [{ id: "battery", kind: "battery", position: { x: 0, y: 0, z: 0 } }],
    lines: [],
  };
}

export function nodeById(f: Formula, id: string): FormulaNode | undefined {
  return f.nodes.find((n) => n.id === id);
}

/** An id no node has yet: n1, n2, … */
export function freshId(f: Formula, prefix = "n"): string {
  const taken = new Set(f.nodes.map((n) => n.id));
  for (let i = 1; ; i++) {
    if (!taken.has(prefix + i)) return prefix + i;
  }
}

/** A node of the given kind at a point on the flat board (z = 0). */
export function makeNode(
  f: Formula,
  piece: { kind: "glyph"; glyph: GlyphType } | { kind: "joint" | "output" | "battery" },
  position: Position,
  on?: string,
): FormulaNode {
  const id = freshId(f, piece.kind === "battery" ? "battery" : "n");
  const place = on === undefined ? { position } : { position, on };
  return piece.kind === "glyph"
    ? { id, kind: "glyph", glyph: piece.glyph, size: 1, ...place }
    : { id, kind: piece.kind, ...place };
}

/** The same node as another kind, keeping its id, place and the object it is on. */
export function withKind(node: FormulaNode, kind: FormulaNode["kind"], defaultGlyph: GlyphType): FormulaNode {
  const { id, position, on } = node;
  const place = on === undefined ? { position } : { position, on };
  if (kind === "glyph") {
    return node.kind === "glyph" ? node : { id, kind, glyph: defaultGlyph, size: 1, ...place };
  }
  return { id, kind, ...place };
}

export function replaceNode(f: Formula, node: FormulaNode): void {
  const i = f.nodes.findIndex((n) => n.id === node.id);
  if (i >= 0) f.nodes[i] = node;
}

/** Removes a node and every line that touches it. */
export function deleteNode(f: Formula, id: string): void {
  f.nodes = f.nodes.filter((n) => n.id !== id);
  f.lines = f.lines.filter((l) => l.from !== id && l.to !== id);
}

/**
 * Joins a and b. If they are on one object but share no face, joints are put where the line must bend
 * (on the edge between faces that meet, or on two edges between opposite faces) where the way round is
 * shortest; between exactly opposite points a joint goes half way. Joints are invisible to the wave.
 */
export function joinNodes(f: Formula, a: string, b: string): void {
  const na = nodeById(f, a), nb = nodeById(f, b);
  const o = na?.on !== undefined && na.on === nb?.on ? objectById(f, na.on) : undefined;
  const bends = o && na && nb ? bendPoints(o, vec(na.position), vec(nb.position)) : [];
  let from = a;
  for (const p of bends) {
    const joint = makeNode(f, { kind: "joint" }, pos(p), o?.id);
    f.nodes.push(joint);
    f.lines.push({ from, to: joint.id });
    from = joint.id;
  }
  f.lines.push({ from, to: b });
}

/** Removes the line between a and b if there is one, else joins them (see joinNodes). */
export function toggleLine(f: Formula, a: string, b: string): void {
  if (a === b) return;
  const k = f.lines.findIndex((l) => (l.from === a && l.to === b) || (l.from === b && l.to === a));
  if (k >= 0) f.lines.splice(k, 1);
  else joinNodes(f, a, b);
}

export function lineCount(f: Formula, id: string): number {
  return f.lines.filter((l) => l.from === id || l.to === id).length;
}

export function lineLabel(from: string, to: string): string {
  return `${from}→${to}`;
}

/** A deep copy that keeps only the formula's own fields. */
export function cloneFormula(f: Formula): Formula {
  const copy: Formula = { schemaVersion: SCHEMA_VERSION, nodes: structuredClone(f.nodes), lines: structuredClone(f.lines) };
  if (f.name !== undefined) copy.name = f.name;
  if (f.objects !== undefined) copy.objects = structuredClone(f.objects);
  if (f.intent !== undefined) copy.intent = structuredClone(f.intent);
  return copy;
}
