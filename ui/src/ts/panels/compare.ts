// The Compare tab: every saved formula side by side, with differences from a chosen baseline.

import { api } from "../api.js";
import { byId, h } from "../dom.js";
import { cents, num, soundingByCircuit } from "../format.js";
import { state } from "../state.js";
import type { Report, SavedFormula } from "../types.js";
import { loadFormula } from "./json-panel.js";

interface Metric {
  label: string;
  get: (r: Report) => number | string | null | undefined;
  numeric: boolean;
}

function runnerUp(r: Report): number | null {
  const c = r.pieces[0]?.candidates ?? [];
  return c[0] && c[1] ? c[1].strength / c[0].strength : null;
}

const METRICS: Metric[] = [
  { label: "Resonance (Hz)", get: (r) => r.resonanceHz, numeric: true },
  { label: "Note", get: (r) => r.resonanceNote, numeric: false },
  { label: "Cents off note", get: (r) => r.resonanceCentsOff, numeric: true },
  { label: "Loudness", get: (r) => r.pieces[0]?.loudness, numeric: true },
  { label: "Runner-up strength ÷ best", get: runnerUp, numeric: true },
  {
    label: "Chord",
    get: (r) => soundingByCircuit(r).map((c) => c.map((p) => `${p.note} ${cents(p.centsOff)}`).join(" · ")).join(" | ") || "silent",
    numeric: false,
  },
  { label: "Pieces sounding", get: (r) => r.pieces.filter((p) => !p.silent).length, numeric: true },
  { label: "Glyphs", get: (r) => r.glyphs.length, numeric: true },
  { label: "Total line length", get: (r) => r.lines.reduce((sum, l) => sum + l.length, 0), numeric: true },
];

export async function refreshCompare(): Promise<void> {
  try {
    state.saved = await api.formulas();
  } catch (e) {
    byId("compare").replaceChildren(h("p", { class: "bad" }, e instanceof Error ? e.message : String(e)));
    return;
  }
  if (!state.saved.some((s) => s.name === state.baseline)) state.baseline = state.saved[0]?.name ?? null;
  renderCompare();
}

function headerCell(s: SavedFormula): HTMLElement {
  const radio = h("input", { type: "radio", name: "baseline", value: s.name, checked: s.name === state.baseline });
  radio.addEventListener("change", () => {
    state.baseline = s.name;
    renderCompare();
  });
  const load = h("button", { type: "button", disabled: s.formula === null }, "Load");
  load.addEventListener("click", () => {
    if (s.formula) loadFormula(s.formula, s.name);
  });
  const remove = h("button", { type: "button" }, "Delete");
  remove.addEventListener("click", async () => {
    if (!confirm(`Delete saved formula "${s.name}"?`)) return;
    await api.deleteFormula(s.name);
    void refreshCompare();
  });
  return h("th", {}, h("label", { title: "Use as baseline" }, radio, " ", s.name), h("br"), load, " ", remove);
}

function cell(s: SavedFormula, metric: Metric, base: SavedFormula | undefined): HTMLElement {
  if (!s.report) return h("td", { class: "bad", title: s.error ?? "" }, "error");
  const v = metric.get(s.report);
  if (v === null || v === undefined) return h("td", {}, "–");
  if (!metric.numeric || typeof v !== "number") return h("td", {}, String(v));
  const b = base?.report ? metric.get(base.report) : undefined;
  let diff: HTMLElement | null = null;
  if (base && s !== base && typeof b === "number" && Math.abs(v - b) > 1e-9) {
    const pct = b !== 0 ? ` (${(((v - b) / Math.abs(b)) * 100).toFixed(1)}%)` : "";
    diff = h("span", { class: `diff ${v > b ? "up" : "down"}` }, `${v > b ? "▲" : "▼"}${num(Math.abs(v - b))}${pct}`);
  }
  return h("td", {}, num(v, 4), diff);
}

function renderCompare(): void {
  const box = byId("compare");
  if (!state.saved.length) {
    box.replaceChildren(h("p", { class: "hint" }, "No saved formulas yet. Name the current formula and press Save."));
    return;
  }
  const base = state.saved.find((s) => s.name === state.baseline && s.report);
  const rows = METRICS.map((m) => h("tr", {}, h("td", {}, m.label), ...state.saved.map((s) => cell(s, m, base))));
  box.replaceChildren(h("table", {},
    h("thead", {}, h("tr", {}, h("th", {}, "Metric"), ...state.saved.map(headerCell))),
    h("tbody", {}, ...rows)));
}
