// Re-runs the simulation shortly after the formula changes, keeping only the latest answer.

import { api, ApiError } from "./api.js";
import { emit, on } from "./events.js";
import { state } from "./state.js";

const DELAY_MS = 80;

let timer: ReturnType<typeof setTimeout> | undefined;
let latest = 0;

export async function simulateNow(): Promise<void> {
  const seq = ++latest;
  try {
    const report = await api.simulate(state.formula);
    if (seq !== latest) return;
    state.report = report;
    state.reportError = null;
  } catch (e) {
    if (seq !== latest) return;
    state.report = null;
    state.reportError = e instanceof ApiError ? [e.message, ...e.problems] : [String(e)];
  }
  emit("report");
}

export function initSimulation(): void {
  on("formula", () => {
    clearTimeout(timer);
    timer = setTimeout(simulateNow, DELAY_MS);
  });
}
