// Writes the comparison boards among the examples. Each puts a few of the engine's test cases on one
// board to show a single comparison, every case with its own battery and out of reach of the others.
// What goes on each board is listed in engine/src/test/resources/comparisons.json. Run with
// `npm run gen:comparisons` after changing that list or the test cases.
//
// A circuit's battery is named after its label ("gap-1"), which the sheet shows; its other nodes get
// the circuit's number in front ("1.n1").
//
// A circuit is a sheet case, a fixture, or written out as paths: "bat@0,0 A@1,0 B*2@4,0 out@5,0".
// Each word is what@x,y (or what@x,y,z off the flat sheet), joined by a line to the word before it. What is bat, out, "." (a joint) or a
// glyph's note, with *size if not 1. A note followed by an octave ("A4", "C#5") is a glyph wrapped in an
// octave tuner for that octave. A bare "@x,y" (or "@x,y,z") goes back to a point already placed there, to
// branch from it or close a loop.
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import type { Formula, FormulaNode, FormulaObject, GlyphType, Intent, Position } from "../src/ts/generated/formula.ts";

interface Comparison {
  file: string;
  label: string;
  group: string;
  /** Optional: what each circuit on the board is meant to do, copied to the board for grading. */
  intent?: Intent;
  circuits: Circuit[];
}

/** One of: a sheet case, by name; a fixture, by file name; or paths. */
interface Circuit {
  label: string;
  case?: string;
  fixture?: string;
  paths?: string[];
}

interface Entry {
  file: string;
  label: string;
  group?: string;
}

const root = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const resources = join(root, "engine/src/test/resources");
const examples = join(root, "ui/src/static/examples");
const PREFIX = "compare-";

/** Empty space between circuits. The hum reaches 5 by default. */
const GAP = 6;

function readJson<T>(path: string): T {
  return JSON.parse(readFileSync(path, "utf8")) as T;
}

const GLYPHS: Record<string, GlyphType> = {
  "C": "ALPHA", "C#": "BETA", "D": "GAMMA", "D#": "DELTA", "E": "ETA", "F": "LAMBDA",
  "F#": "MU", "G": "PI", "G#": "SIGMA", "A": "UPSILON", "A#": "PHI", "B": "CHI",
};

function makeNode(id: string, what: string, size: number, position: Position): FormulaNode {
  if (what === "bat") return { id: "battery", kind: "battery", position };
  if (what === "out") return { id, kind: "output", position };
  if (what === ".") return { id, kind: "joint", position };
  const m = /^([A-G]#?)(\d)?$/.exec(what);
  const glyph = m ? GLYPHS[m[1]!] : undefined;
  if (!m || !glyph) throw new Error(`No glyph sounds "${what}"`);
  const node: FormulaNode = { id, kind: "glyph", glyph, size, position };
  if (m[2] !== undefined) node.tuner = { octave: Number(m[2]) };
  return node;
}

function parsePaths(paths: string[]): Formula {
  const f: Formula = { schemaVersion: 1, nodes: [], lines: [] };
  for (const path of paths) {
    let previous: string | undefined;
    for (const word of path.split(" ")) {
      const m = /^([^@*]*)(?:\*([\d.]+))?@(-?[\d.]+),(-?[\d.]+)(?:,(-?[\d.]+))?$/.exec(word);
      if (!m) throw new Error(`Cannot read "${word}" in "${path}"`);
      const x = Number(m[3]), y = Number(m[4]), z = Number(m[5] ?? 0);
      let node = f.nodes.find((n) => n.position.x === x && n.position.y === y && n.position.z === z);
      if (!m[1] !== !!node) throw new Error(`"${word}" in "${path}": ${node ? "point already used" : "no point there"}`);
      if (!node) {
        node = makeNode(`n${f.nodes.length}`, m[1] ?? "", Number(m[2] ?? 1), { x, y, z });
        f.nodes.push(node);
      }
      if (previous) f.lines.push({ from: previous, to: node.id });
      previous = node.id;
    }
  }
  return f;
}

/** The lowest and highest y an object reaches. */
function yRange(o: FormulaObject): number[] {
  const half = o.shape === "box" ? o.height / 2
    : o.shape === "sphere" || o.axis !== "y" ? o.radius : o.length / 2;
  return [o.position.y - half, o.position.y + half];
}

function writeJson(path: string, value: unknown): void {
  writeFileSync(path, JSON.stringify(value, null, 2) + "\n");
}

const cases = new Map(readJson<{ formula: Formula }[]>(join(resources, "sheet-cases.json"))
  .map((c) => [c.formula.name, c.formula]));
const comparisons = readJson<Comparison[]>(join(resources, "comparisons.json"));

function load(circuit: Circuit): Formula {
  if (circuit.paths) return parsePaths(circuit.paths);
  if (circuit.fixture) return readJson<Formula>(join(resources, "fixtures", `${circuit.fixture}.json`));
  const f = cases.get(circuit.case);
  if (!f) throw new Error(`No sheet case "${circuit.case}"`);
  return f;
}

for (const { file, label, intent, circuits } of comparisons) {
  const board: Formula = { schemaVersion: 1, name: label, nodes: [], lines: [] };
  if (intent) board.intent = intent;
  let top = 0;
  circuits.forEach((circuit, i) => {
    const f = load(circuit);
    const battery = f.nodes.find((n) => n.kind === "battery")?.id;
    const rename = (id: string): string => (id === battery ? circuit.label : `${i + 1}.${id}`);
    const objects = f.objects ?? [];
    const ys = [...f.nodes.map((n) => n.position.y), ...objects.flatMap(yRange)];
    const dy = top - Math.floor(Math.min(...ys));
    const renameObject = (id: string): string => `${i + 1}.${id}`;
    for (const n of f.nodes) {
      const moved = { ...n, id: rename(n.id), position: { ...n.position, y: n.position.y + dy } } as FormulaNode;
      if (n.on !== undefined) moved.on = renameObject(n.on);
      board.nodes.push(moved);
    }
    for (const l of f.lines) board.lines.push({ from: rename(l.from), to: rename(l.to) });
    for (const o of objects) {
      (board.objects ??= []).push({ ...o, id: renameObject(o.id), position: { ...o.position, y: o.position.y + dy } });
    }
    top = Math.ceil(Math.max(...ys)) + dy + GAP;
  });
  writeJson(join(examples, file), board);
}

const index = join(examples, "index.json");
const others = readJson<Entry[]>(index).filter((e) => !e.file.startsWith(PREFIX));
writeJson(index, [...others, ...comparisons.map(({ file, label, group }) => ({ file, label, group }))]);
console.log(`Wrote ${comparisons.length} comparison boards`);
