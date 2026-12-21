// The Settings tab: the provisional physics constants.

import { api } from "../api.js";
import { all, byId, h } from "../dom.js";
import { emit } from "../events.js";
import { state } from "../state.js";
import { forgetReports } from "./compare.js";

function renderSettings(): void {
  byId("settings-rows").replaceChildren(...state.settings.map((s) => h("tr", {},
    h("td", {}, h("code", {}, s.key)),
    h("td", {}, h("input", { type: "number", step: "any", "data-key": s.key, value: s.value })),
    h("td", {}, s.defaultValue),
    h("td", { class: "desc" }, s.description))));
}

async function saveSettings(): Promise<void> {
  const changes: Record<string, number> = {};
  for (const input of all<HTMLInputElement>("#settings-rows input[data-key]")) {
    const v = parseFloat(input.value);
    if (!Number.isNaN(v) && input.dataset.key) changes[input.dataset.key] = v;
  }
  try {
    state.settings = await api.saveSettings(changes);
  } catch (e) {
    alert(e instanceof Error ? e.message : String(e));
    return;
  }
  renderSettings();
  forgetReports();
  emit("formula", { keepPanel: true }); // re-run the current formula
  emit("saved");
}

function fillDefaults(): void {
  for (const s of state.settings) {
    const input = document.querySelector<HTMLInputElement>(`#settings-rows input[data-key="${CSS.escape(s.key)}"]`);
    if (input) input.value = String(s.defaultValue);
  }
}

export async function initSettings(): Promise<void> {
  byId("settings-save").addEventListener("click", () => void saveSettings());
  byId("settings-defaults").addEventListener("click", fillDefaults);
  state.settings = await api.settings();
  renderSettings();
}
