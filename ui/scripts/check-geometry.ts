// Checks the UI's copy of the curve and surface rules (src/ts/geometry.ts, as compiled into dist/)
// against the cases the engine is checked against too (engine/src/test/resources/geometry-cases.json,
// GeometryCasesTest), so the two can't drift apart. Run by `npm run build`; exits non-zero on a mismatch.
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import type { Vec } from "../src/ts/geometry.ts";
import type { Formula, FormulaObject } from "../src/ts/generated/formula.ts";

interface LineCase {
  name: string;
  object: string;
  a: Vec;
  b: Vec;
  facesA: string[];
  facesB: string[];
  curve: "arc" | "helix" | "straight";
  length: number;
  turn?: number;
  mid: Vec;
}
interface RefusedCase { name: string; object: string; a: Vec; b: Vec; problem: string }
interface PointCase { name: string; object: string; point: Vec; faces: string[] }
interface Cases { objects: FormulaObject[]; lines: LineCase[]; refused: RefusedCase[]; points: PointCase[] }

const here = dirname(fileURLToPath(import.meta.url));
const cases = JSON.parse(readFileSync(join(here, "../../engine/src/test/resources/geometry-cases.json"), "utf8")) as Cases;
const G = (await import(pathToFileURL(join(here, "../dist/js/geometry.js")).href)) as typeof import("../src/ts/geometry.ts");

const CLOSE = 1e-9;
const failures: string[] = [];
const expect = (name: string, what: string, ok: boolean, got: unknown, want: unknown): void => {
  if (!ok) failures.push(`${name}: ${what} is ${JSON.stringify(got)}, expected ${JSON.stringify(want)}`);
};
const same = (a: string[], b: string[]): boolean => a.length === b.length && a.every((x, k) => x === b[k]);
const near = (a: number, b: number): boolean => Math.abs(a - b) <= CLOSE;
const object = (id: string): FormulaObject => {
  const o = cases.objects.find((x) => x.id === id);
  if (!o) throw new Error(`No object ${id}`);
  return o;
};
const board = (c: { object: string; a: Vec; b: Vec }): Formula => ({
  schemaVersion: 1,
  objects: [object(c.object)],
  nodes: [
    { id: "a", kind: "battery", position: G.pos(c.a), on: c.object },
    { id: "b", kind: "output", position: G.pos(c.b), on: c.object },
  ],
  lines: [{ from: "a", to: "b" }],
});

for (const c of cases.lines) {
  const o = object(c.object), f = board(c), line = f.lines[0]!;
  const fa = G.facesOf(o, c.a).sort(), fb = G.facesOf(o, c.b).sort();
  expect(c.name, "facesA", same(fa, c.facesA), fa, c.facesA);
  expect(c.name, "facesB", same(fb, c.facesB), fb, c.facesB);
  const curve = G.curveOf(f, line), kind = curve?.kind ?? "straight";
  expect(c.name, "curve", kind === c.curve, kind, c.curve);
  const length = G.lineLength(f, line);
  expect(c.name, "length", near(length, c.length), length, c.length);
  if (curve && c.turn !== undefined) {
    const turn = curve.turn(c.a, c.b);
    expect(c.name, "turn", near(turn, c.turn), turn, c.turn);
  }
  const mid = G.linePoints(f, line, 2)[1]!;
  expect(c.name, "mid", mid.every((v, k) => near(v, c.mid[k]!)), mid, c.mid);
  const bends = G.bendPoints(o, c.a, c.b);
  expect(c.name, "bends the editor adds", bends.length === 0, bends.length, 0);
}

for (const c of cases.refused) {
  const bends = G.bendPoints(object(c.object), c.a, c.b);
  expect(c.name, "bends the editor adds", bends.length > 0, bends.length, "at least 1");
}

for (const c of cases.points) {
  const faces = G.facesOf(object(c.object), c.point).sort();
  expect(c.name, "faces", same(faces, c.faces), faces, c.faces);
}

const total = cases.lines.length + cases.refused.length + cases.points.length;
if (failures.length) {
  console.error(`check-geometry: ${failures.length} problem(s) in ${total} cases`);
  for (const x of failures) console.error(`  ${x}`);
  process.exit(1);
}
console.log(`check-geometry: the UI's geometry agrees with all ${total} shared cases`);
