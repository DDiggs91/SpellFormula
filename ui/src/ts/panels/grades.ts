// The Effectiveness section of the Results panel: how each circuit does against the formula's intent.

import { h } from "../dom.js";
import { cents, hasCircuits, num, pieceClass } from "../format.js";
import type { CircuitGrades, Evaluation, Intent, Measure, Report } from "../types.js";

/** Bar colour band for a 0 to 1 grade. */
function band(points: number): string {
  return points >= 0.8 ? "good" : points >= 0.4 ? "mid" : "poor";
}

function gradeBar(points: number): HTMLElement {
  const bar = h("span", { class: `grade-bar ${band(points)}` });
  bar.style.width = `${Math.max(2, 60 * points)}px`;
  return h("span", { class: "grade" }, bar, points.toFixed(2));
}

function intentText(i: Intent): string {
  const parts = [i.notes.join(" ")];
  if (i.minLoudness !== undefined) parts.push(`loudness ≥ ${i.minLoudness}`);
  if (i.maxWidth !== undefined) parts.push(`width ≤ ${i.maxWidth}`);
  if (i.maxHeight !== undefined) parts.push(`height ≤ ${i.maxHeight}`);
  if (i.maxDepth !== undefined) parts.push(`depth ≤ ${i.maxDepth}`);
  return parts.join(" · ");
}

function noteRow(c: CircuitGrades): HTMLElement {
  return h("p", { class: "grade-notes" }, ...c.notes.flatMap((n, i) => [
    i > 0 ? " · " : "",
    n.piece === undefined
      ? h("span", { class: "missing", title: "No piece sounds this note" }, `${n.intended} missing`)
      : h("span", { class: `piece-text ${pieceClass(n.piece)}`, title: `${n.points.toFixed(2)} points` },
        `${n.intended} → ${n.sounded ?? "?"} ${cents(n.centsOff)}`),
  ]));
}

function measureRow(m: Measure): HTMLElement {
  return h("tr", { title: m.detail },
    h("td", {}, m.name),
    h("td", {}, m.points === undefined ? h("span", { class: "hint" }, "–") : gradeBar(m.points)),
    h("td", {}, m.value === undefined ? "–" : num(m.value)),
    h("td", {}, m.target === undefined ? "" : num(m.target)));
}

function circuitSection(r: Report, c: CircuitGrades): HTMLElement {
  const shown = c.measures.filter((m) => m.status !== "not modelled");
  const later = c.measures.filter((m) => m.status === "not modelled");
  const laterText = later.map((m) => (m.target === undefined ? m.name : `${m.name} (target ${num(m.target)})`));
  return h("div", { class: "grades" },
    hasCircuits(r) ? h("h3", {}, `Circuit ${c.battery}`) : null,
    noteRow(c),
    h("table", { class: "grade-table" },
      h("thead", {}, h("tr", {},
        h("th", {}, "Measure"),
        h("th", { title: "0 to 1: the more the better" }, "Points"),
        h("th", {}, "Value"),
        h("th", {}, "Target"))),
      h("tbody", {}, ...shown.map(measureRow))),
    laterText.length ? h("p", { class: "hint" }, `Not modelled yet: ${laterText.join(", ")}`) : null);
}

/** The section, or null when the formula has no intent. */
export function gradesSection(r: Report): HTMLElement | null {
  const ev: Evaluation | null = r.evaluation;
  if (!ev) return null;
  return h("div", { class: "effectiveness" },
    h("h3", {}, "Effectiveness", h("span", { class: "hint" }, `intent: ${intentText(ev.intent)}`)),
    ...ev.circuits.map((c) => circuitSection(r, c)));
}
