// The Selected panel: the chosen point or line, with fields to edit it.

import { byId, h } from "../dom.js";
import { emit } from "../events.js";
import { num, plural } from "../format.js";
import { lineCount, lineLabel, nodeById, replaceNode, withKind } from "../formula.js";
import { deleteSelected } from "../sheet/interaction.js";
import { state } from "../state.js";
import type { FormulaNode, GlyphNode, GlyphType } from "../types.js";

const KINDS: FormulaNode["kind"][] = ["battery", "glyph", "joint", "output"];

/** A labelled number box that edits part of the formula. */
function numberField(label: string, value: number, step: number, set: (v: number) => void): HTMLElement[] {
  const input = h("input", { type: "number", step, value });
  input.addEventListener("change", () => {
    const v = parseFloat(input.value);
    if (Number.isNaN(v)) return;
    set(v);
    emit("formula", { keepPanel: true });
  });
  return [h("dt", {}, label), h("dd", {}, input)];
}

function readOnlyField(label: string, value: string, title: string): HTMLElement[] {
  return [h("dt", {}, label), h("dd", { title }, h("input", { type: "text", value, disabled: true }))];
}

function deleteButton(): HTMLElement {
  const button = h("button", { type: "button" }, "Delete");
  button.addEventListener("click", deleteSelected);
  return h("div", { class: "row" }, button);
}

function defaultGlyph(): GlyphType {
  return state.glyphTypes.find((t) => t.note === "A")?.id ?? "UPSILON";
}

const OCTAVES = [0, 1, 2, 3, 4, 5, 6, 7, 8];

/** The octave tuner wrapped around a glyph: none, or the octave it holds the glyph to. */
function tunerField(node: GlyphNode): HTMLElement[] {
  const note = state.glyphTypes.find((t) => t.id === node.glyph)?.note ?? "";
  const select = h("select", { "aria-label": "Octave tuner" },
    h("option", { value: "", selected: !node.tuner }, "none"),
    ...OCTAVES.map((o) => h("option", { value: String(o), selected: node.tuner?.octave === o }, `${note}${o}`)));
  select.addEventListener("change", () => {
    if (select.value === "") delete node.tuner;
    else node.tuner = { octave: Number(select.value) };
    emit("formula", { keepPanel: true });
  });
  return [h("dt", { title: "Holds the glyph to one octave of its note, at the cost of extra wear" }, "Tuner"),
    h("dd", {}, select)];
}

function nodePanel(node: FormulaNode): HTMLElement[] {
  const kind = h("select", { "aria-label": "Kind" },
    ...KINDS.map((k) => h("option", { value: k, selected: k === node.kind }, k)));
  kind.addEventListener("change", () => {
    replaceNode(state.formula, withKind(node, kind.value as FormulaNode["kind"], defaultGlyph()));
    emit("formula", {});
  });
  const header = h("p", {}, h("strong", {}, node.id), " ", kind);
  const fields: HTMLElement[] = [];

  if (node.kind === "glyph") {
    const type = h("select", { "aria-label": "Glyph" }, ...state.glyphTypes.map((t) =>
      h("option", { value: t.id, selected: t.id === node.glyph }, `${t.symbol} ${t.name} (${t.note})`)));
    type.addEventListener("change", () => {
      node.glyph = type.value as GlyphType;
      emit("formula", {});
    });
    header.append(" ", type);
    fields.push(...numberField("Size", node.size, 0.1, (v) => (node.size = Math.max(0.05, v))), ...tunerField(node));
  }
  const p = node.position;
  fields.push(
    ...numberField("x", p.x, 0.25, (v) => (p.x = v)),
    ...numberField("y", p.y, 0.25, (v) => (p.y = v)),
    ...readOnlyField("z", String(p.z), "The board is flat for now: every z is 0"),
  );

  const lines = lineCount(state.formula, node.id);
  const end = lines === 1 && node.kind !== "battery" ? (node.kind === "glyph" ? " · dead end" : " · open end") : "";
  const note = node.kind === "battery" ? "its end of the line is held still" : `${plural(lines, "line")}${end}`;
  return [header, h("dl", { class: "fields" }, ...fields), h("p", { class: "hint" }, note), deleteButton()];
}

function linePanel(index: number): HTMLElement[] | null {
  const line = state.formula.lines[index];
  if (!line) return null;
  const a = nodeById(state.formula, line.from), b = nodeById(state.formula, line.to);
  const length = a && b ? Math.hypot(b.position.x - a.position.x, b.position.y - a.position.y, b.position.z - a.position.z) : NaN;
  return [h("p", {}, h("strong", {}, `Line ${lineLabel(line.from, line.to)}`)), h("p", {}, `Length ${num(length)}`), deleteButton()];
}

export function renderSelected(): void {
  const sel = state.selected;
  let content: HTMLElement[] | null = null;
  if (sel?.t === "node") {
    const node = nodeById(state.formula, sel.id);
    if (node) content = nodePanel(node);
  } else if (sel?.t === "line") {
    content = linePanel(sel.index);
  }
  byId("selected-body").replaceChildren(...(content ?? [h("p", { class: "hint" }, "Click a point, a line or the battery.")]));
}
