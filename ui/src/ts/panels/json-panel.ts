// The Formula JSON box and the example list: the formula as text, editable, and ready-made formulas.

import { api, ApiError } from "../api.js";
import { byId, h } from "../dom.js";
import { emit } from "../events.js";
import { cloneFormula } from "../formula.js";
import { fitView } from "../sheet/view.js";
import { state } from "../state.js";
import type { Formula } from "../types.js";

const box = (): HTMLTextAreaElement => byId<HTMLTextAreaElement>("json");

/** True while the box holds edits that have not been applied. */
let dirty = false;

function setDirty(value: boolean): void {
  dirty = value;
  box().classList.toggle("dirty", value);
}

function showProblems(lines: string[]): void {
  byId("json-problems").replaceChildren(...lines.map((line) => h("li", {}, line)));
}

/** Shows the current formula, unless the box has unapplied edits. */
export function refreshJson(force = false): void {
  if (dirty && !force) return;
  box().value = JSON.stringify(state.formula, null, 2);
  setDirty(false);
  showProblems([]);
}

/** Replaces the whole formula, as Load, New, Apply and the examples do. */
export function loadFormula(formula: Formula, name: string): void {
  state.formula = cloneFormula(formula);
  state.selected = null;
  byId<HTMLInputElement>("name").value = name;
  refreshJson(true);
  emit("formula", {});
  emit("selection");
  fitView();
}

/** Checks the box's text on the server (which validates it against the schema), then uses it. */
async function apply(): Promise<void> {
  const text = box().value;
  let parsed: Formula;
  try {
    parsed = JSON.parse(text) as Formula;
  } catch (e) {
    showProblems([`Not valid JSON: ${e instanceof Error ? e.message : String(e)}`]);
    return;
  }
  try {
    await api.simulate(text);
  } catch (e) {
    // The simulator may refuse a layout the format allows (crossing lines…); the formula is still usable.
    if (e instanceof ApiError && e.problems.length) {
      showProblems([e.message, ...e.problems]);
      return;
    }
  }
  loadFormula(parsed, parsed.name ?? byId<HTMLInputElement>("name").value);
}

async function loadExamples(): Promise<void> {
  const select = byId<HTMLSelectElement>("examples");
  const examples = await api.examples();
  const groups = new Map<string, HTMLElement>();
  for (const ex of examples) {
    const option = h("option", { value: ex.file }, ex.label);
    if (!ex.group) {
      select.append(option);
      continue;
    }
    let group = groups.get(ex.group);
    if (!group) {
      group = h("optgroup", { label: ex.group });
      groups.set(ex.group, group);
      select.append(group);
    }
    group.append(option);
  }
  select.addEventListener("change", async () => {
    const file = select.value;
    select.value = "";
    if (!file) return;
    const label = examples.find((ex) => ex.file === file)?.label ?? file;
    loadFormula(await api.example(file), label);
  });
}

/** Loads the first example, so the sheet does not start empty. */
export async function loadFirstExample(): Promise<void> {
  const [first] = await api.examples();
  if (first) loadFormula(await api.example(first.file), first.label);
}

export async function initJsonPanel(): Promise<void> {
  box().addEventListener("input", () => setDirty(true));
  byId("json-apply").addEventListener("click", () => void apply());
  byId("json-revert").addEventListener("click", () => refreshJson(true));
  box().addEventListener("keydown", (e) => {
    if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) {
      e.preventDefault();
      void apply();
    }
  });
  await loadExamples();
}
