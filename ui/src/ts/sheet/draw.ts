// Draws the formula, its waves and its arrows on the sheet. Points carry data-node="id" and lines
// data-line="index", which interaction.ts uses to tell what was clicked.

import { checked, s } from "../dom.js";
import { cents, detuneColour, pieceClass } from "../format.js";
import { lineLabel, nodeById } from "../formula.js";
import { glyphInfo, isSelectedLine, isSelectedNode, state } from "../state.js";
import type { FormulaNode, GlyphResult, LineResult } from "../types.js";
import { sheet, toScreen } from "./view.js";

/** Height in pixels of a wave's highest point. */
const WAVE_PX = 14;

function glyphRadius(size: number): number {
  return Math.max(10, 14 * Math.sqrt(size));
}

/** A small vertical arrow centred on (x, y): up when value > 0, a flat dash when about 0. */
function arrow(x: number, y: number, value: number, fraction: number, cls: string, tip: string): SVGGElement {
  const g = s("g", { class: `arrow ${cls}` });
  if (Math.abs(value) < 0.05) {
    g.append(s("line", { x1: x - 4, y1: y, x2: x + 4, y2: y }));
  } else {
    const len = 8 + 22 * Math.min(1, fraction);
    const dir = value > 0 ? -1 : 1; // screen y grows downward
    const tipY = y + (dir * len) / 2, tailY = y - (dir * len) / 2;
    g.append(
      s("line", { x1: x, y1: tailY, x2: x, y2: tipY - dir * 3 }),
      s("path", { d: `M ${x - 4} ${tipY - dir * 5} L ${x} ${tipY} L ${x + 4} ${tipY - dir * 5} Z` }),
    );
  }
  g.append(s("title", {}, tip));
  return g;
}

function pushTip(what: string, p: number, by: string): string {
  if (Math.abs(p) < 0.05) return `${what} has almost no effect on its piece's pitch`;
  return `${what} pushes its piece's pitch ${p > 0 ? "up" : "down"}: ${cents(p)} per +100% ${by} (first-order estimate)`;
}

function drawGrid(svg: SVGSVGElement, width: number, height: number): void {
  const { scale, ox, oy } = state.view;
  const step = scale > 90 ? 0.25 : 1;
  const cls = (v: number): string => (v === 0 ? "axis" : Number.isInteger(v) ? "grid-major" : "grid-minor");
  for (let x = Math.floor(-ox / scale); x <= Math.ceil((width - ox) / scale); x += step) {
    const sx = x * scale + ox;
    svg.append(s("line", { x1: sx, y1: 0, x2: sx, y2: height, class: cls(x) }));
  }
  for (let y = Math.floor(-oy / scale); y <= Math.ceil((height - oy) / scale); y += step) {
    const sy = y * scale + oy;
    svg.append(s("line", { x1: 0, y1: sy, x2: width, y2: sy, class: cls(y) }));
  }
}

function drawLines(svg: SVGSVGElement, lineResults: LineResult[], maxPush: number): void {
  const f = state.formula;
  f.lines.forEach((line, li) => {
    const a = nodeById(f, line.from), b = nodeById(f, line.to);
    if (!a || !b) return;
    const [ax, ay] = toScreen(a.position.x, a.position.y);
    const [bx, by] = toScreen(b.position.x, b.position.y);
    const res = lineResults[li];
    const label = `Line ${lineLabel(line.from, line.to)}`;
    const g = s("g", {
      class: ["line", res ? pieceClass(res.piece) : "", isSelectedLine(li) ? "selected" : ""].join(" "),
      "data-line": li,
    });
    g.append(s("line", { x1: ax, y1: ay, x2: bx, y2: by, class: "chain" }));
    if (res && res.wave.length > 1 && checked("waves")) {
      const len = Math.hypot(bx - ax, by - ay) || 1;
      const nx = -(by - ay) / len, ny = (bx - ax) / len;
      const points = res.wave.map((height, q) => {
        const t = q / (res.wave.length - 1);
        return `${ax + (bx - ax) * t - nx * height * WAVE_PX},${ay + (by - ay) * t - ny * height * WAVE_PX}`;
      });
      g.append(s("polyline", { points: points.join(" "), class: "wave" }));
    }
    g.append(s("line", { x1: ax, y1: ay, x2: bx, y2: by, class: "hit" }, s("title", {}, label)));
    svg.append(g);
    if (res && res.pushCents !== null && checked("arrows")) {
      svg.append(arrow((ax + bx) / 2, (ay + by) / 2 + 22, res.pushCents, Math.abs(res.pushCents) / maxPush, "push",
        pushTip(label, res.pushCents, "length")));
    }
  });
}

function drawNode(svg: SVGSVGElement, n: FormulaNode, res: GlyphResult | undefined, maxPush: number): void {
  const [sx, sy] = toScreen(n.position.x, n.position.y);
  const g = s("g", { class: `node ${n.kind}${isSelectedNode(n.id) ? " selected" : ""}`, "data-node": n.id });
  switch (n.kind) {
    case "battery":
      g.append(s("rect", { x: sx - 18, y: sy - 12, width: 36, height: 24, rx: 4 }), s("text", { x: sx, y: sy }, "BAT"),
        s("title", {}, `Battery ${n.id}`));
      if (state.formula.nodes.filter((other) => other.kind === "battery").length > 1) {
        g.append(s("text", { x: sx - 18, y: sy - 34, class: "battery-id" }, n.id));
      }
      break;
    case "output":
      g.append(s("rect", { x: sx - 13, y: sy - 8, width: 26, height: 16, rx: 8 }), s("text", { x: sx, y: sy }, "OUT"),
        s("title", {}, `Output ${n.id}`));
      break;
    case "joint":
      g.append(s("circle", { cx: sx, cy: sy, r: 6 }), s("title", {}, `Joint ${n.id}`));
      break;
    case "glyph": {
      const info = glyphInfo(n.glyph);
      const r = glyphRadius(n.size);
      g.append(
        s("circle", { cx: sx, cy: sy, r, fill: detuneColour(res?.detuneCents) }),
        s("text", { x: sx, y: sy, class: "sym" }, info?.symbol ?? "?"),
        s("text", { x: sx, y: sy - r - 6 - (n.tuner ? 4 : 0), class: "order" },
          `${n.id} · ${info?.note ?? ""}${n.tuner ? n.tuner.octave : ""}`),
      );
      if (n.tuner) {
        g.append(s("circle", { cx: sx, cy: sy, r: r + 4, class: "tuner" },
          s("title", {}, `Octave tuner: glyph ${n.id} acts only in octave ${n.tuner.octave}`)));
      }
      if (res && res.detuneCents !== null) {
        g.append(s("text", { x: sx, y: sy + r + 13, class: "hum" },
          `${cents(res.detuneCents)} · infl ${res.influence?.toFixed(2) ?? "–"}`));
      }
      if (res && res.pushCents !== null && res.detuneCents !== null && checked("arrows")) {
        const d = res.detuneCents;
        svg.append(
          arrow(sx + r + 9, sy, res.pushCents, Math.abs(res.pushCents) / maxPush, "push",
            pushTip(`Glyph ${n.id}`, res.pushCents, "size")),
          arrow(sx + r + 21, sy, d, Math.abs(d) / 100, "detune", Math.abs(d) < 0.05
            ? `The pitch is on glyph ${n.id}'s own note`
            : `The pitch is ${cents(d)} ${d > 0 ? "sharp of" : "flat of"} glyph ${n.id}'s own note`),
        );
      }
      break;
    }
  }
  if (n.position.z !== 0) {
    // The sheet is seen from above, so a point off it is labelled with its height.
    const left = n.kind === "glyph" ? glyphRadius(n.size) : n.kind === "battery" ? 18 : n.kind === "output" ? 13 : 6;
    g.append(s("text", { x: sx - left - 5, y: sy, class: "height" }, s("title", {}, "Height above the sheet"),
      `z ${n.position.z}`));
  }
  svg.append(g);
}

export function draw(): void {
  const svg = sheet();
  svg.replaceChildren();
  const { width, height } = svg.getBoundingClientRect();
  drawGrid(svg, width, height);

  const r = state.report;
  const lineResults = r && r.lines.length === state.formula.lines.length ? r.lines : [];
  const glyphResults = new Map((r?.glyphs ?? []).map((g) => [g.node, g]));
  const maxPush = Math.max(1e-9, ...[...lineResults, ...glyphResults.values()].map((x) => Math.abs(x.pushCents ?? 0)));

  drawLines(svg, lineResults, maxPush);
  for (const n of state.formula.nodes) {
    drawNode(svg, n, glyphResults.get(n.id), maxPush);
  }
}
