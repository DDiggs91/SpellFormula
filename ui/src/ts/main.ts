// Entry point: wires the modules together through events and loads the first formula.

import { api } from "./api.js";
import { on } from "./events.js";
import { initCompare, refreshCompare } from "./panels/compare.js";
import { initHeader } from "./panels/header.js";
import { initJsonPanel, loadFirstExample, refreshJson } from "./panels/json-panel.js";
import { initObjects, refreshSurfaces } from "./panels/objects.js";
import { initPalette, showPlacing } from "./panels/palette.js";
import { renderResults } from "./panels/results.js";
import { renderSelected } from "./panels/selected.js";
import { initSettings } from "./panels/settings.js";
import { draw } from "./sheet/draw.js";
import { initInteraction } from "./sheet/interaction.js";
import { refresh3d } from "./sheet/mode.js";
import { initSimulation } from "./simulation.js";
import { state } from "./state.js";

function wire(): void {
  on("formula", ({ keepPanel }) => {
    refreshSurfaces();
    draw();
    refresh3d();
    if (!keepPanel) renderSelected();
    refreshJson();
  });
  on("selection", () => {
    draw();
    refresh3d();
    renderSelected();
  });
  on("view", draw);
  on("report", () => {
    draw();
    refresh3d();
    renderResults();
  });
  on("placing", showPlacing);
  on("saved", () => void refreshCompare());
  window.addEventListener("resize", draw);
}

async function start(): Promise<void> {
  wire();
  initSimulation();
  initInteraction();
  initHeader();
  initCompare();
  initObjects();
  state.glyphTypes = await api.glyphs();
  initPalette();
  await Promise.all([initJsonPanel(), initSettings(), refreshCompare()]);
  await loadFirstExample();
}

start().catch((e: unknown) => {
  console.error(e);
  alert(`The workbench could not start: ${e instanceof Error ? e.message : String(e)}`);
});
