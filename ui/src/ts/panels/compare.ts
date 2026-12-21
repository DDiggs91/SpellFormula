// The Compare tab: every saved formula side by side, with differences from a chosen baseline. The list
// arrives without results; they are simulated one at a time, and only while the tab is open.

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

/** Reports by formula JSON, so nothing is simulated twice. Dropped when the physics settings change. */
const reports = new Map<string, Report>();
let latestList = 0;
let filling = false;
let settingsVersion = 0;
/** Names of the big formulas the user asked to simulate. */
const asked = new Set<string>();
/** Formulas with more points than this wait to be asked. */
const AUTO_NODES = 100;

/** Forgets every report, since they belong to the old settings. */
export function forgetReports(): void {
  reports.clear();
  settingsVersion++;
}

export async function refreshCompare(): Promise<void> {
  const seq = ++latestList;
  try {
    const saved = await api.formulas();
    if (seq !== latestList) return;
    state.saved = saved;
  } catch (e) {
    if (seq !== latestList) return;
    byId("compare").replaceChildren(h("p", { class: "bad" }, e instanceof Error ? e.message : String(e)));
    return;
  }
  if (!state.saved.some((s) => s.name === state.baseline)) state.baseline = state.saved[0]?.name ?? null;
  renderCompare();
  void fillReports();
}

/** True for a formula so big that it is simulated only when asked (it can take most of a minute). */
function waitsForAsk(s: SavedFormula): boolean {
  return (s.formula?.nodes.length ?? 0) > AUTO_NODES && !asked.has(s.name);
}

/** Simulates the saved formulas that have no report yet, one at a time, smallest first, until the tab is left. */
async function fillReports(): Promise<void> {
  if (filling) return; // the running loop picks up any change to the list
  filling = true;
  try {
    while (!byId("compare").hidden) {
      for (const s of state.saved) s.report ??= reports.get(JSON.stringify(s.formula));
      const next = state.saved.filter((s) => s.formula && !s.report && !s.error && !waitsForAsk(s))
        .sort((a, b) => (a.formula?.nodes.length ?? 0) - (b.formula?.nodes.length ?? 0))[0];
      renderCompare();
      if (!next?.formula) return;
      const rules = settingsVersion;
      try {
        const report = await api.simulate(next.formula);
        if (rules === settingsVersion) reports.set(JSON.stringify(next.formula), report);
      } catch (e) {
        next.error = e instanceof Error ? e.message : String(e);
      }
    }
  } finally {
    filling = false;
  }
}

/** Starts filling in results when the tab is opened. Call after the tabs themselves are set up. */
export function initCompare(): void {
  document.querySelector('.tab[data-tab="compare"]')?.addEventListener("click", () => void fillReports());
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
  const simulate = h("button", { type: "button", title: "A big formula: this can take a minute" }, "Simulate");
  simulate.addEventListener("click", () => {
    asked.add(s.name);
    renderCompare();
    void fillReports();
  });
  const wait = !s.report && !s.error && waitsForAsk(s);
  return h("th", {}, h("label", { title: "Use as baseline" }, radio, " ", s.name), h("br"), load, " ", remove, wait ? " " : null, wait ? simulate : null);
}

function cell(s: SavedFormula, metric: Metric, base: SavedFormula | undefined): HTMLElement {
  if (s.error) return h("td", { class: "bad", title: s.error }, "error");
  if (!s.report) return waitsForAsk(s) ? h("td", { title: "Big formula: press Simulate" }, "–") : h("td", { title: "Simulating" }, "…");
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
