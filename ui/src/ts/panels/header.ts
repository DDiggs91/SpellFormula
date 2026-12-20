// The header bar (save, new, fit, display toggles) and the footer tabs.

import { api } from "../api.js";
import { all, byId } from "../dom.js";
import { emit } from "../events.js";
import { emptyFormula } from "../formula.js";
import { fitView } from "../sheet/view.js";
import { state } from "../state.js";
import { loadFormula } from "./json-panel.js";

async function save(): Promise<void> {
  const name = byId<HTMLInputElement>("name").value.trim();
  if (!name) {
    alert("Give the formula a name first.");
    return;
  }
  try {
    await api.saveFormula(name, state.formula);
  } catch (e) {
    alert(e instanceof Error ? e.message : String(e));
    return;
  }
  state.formula.name = name;
  emit("formula", { keepPanel: true });
  emit("saved");
}

function startNew(): void {
  const formula = emptyFormula();
  loadFormula(formula, "");
  const battery = formula.nodes[0];
  if (battery) {
    state.selected = { t: "node", id: battery.id };
    emit("selection");
  }
}

function initTabs(): void {
  const tabs = all<HTMLButtonElement>(".tab");
  for (const tab of tabs) {
    tab.addEventListener("click", () => {
      for (const t of tabs) t.classList.toggle("active", t === tab);
      for (const panel of all(".panel")) panel.hidden = panel.id !== tab.dataset.tab;
    });
  }
}

export function initHeader(): void {
  byId("save").addEventListener("click", () => void save());
  byId("new").addEventListener("click", startNew);
  byId("fit").addEventListener("click", fitView);
  for (const id of ["snap", "waves", "arrows"]) {
    byId(id).addEventListener("change", () => emit("view"));
  }
  initTabs();
}
