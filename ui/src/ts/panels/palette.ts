// The Draw tools: which piece a click on the sheet places.

import { all, byId, h } from "../dom.js";
import { emit } from "../events.js";
import { type Placing, state } from "../state.js";

function samePlacing(a: Placing, b: Placing): boolean {
  if (!a || !b || a.kind !== b.kind) return false;
  return a.kind !== "glyph" || (b.kind === "glyph" && a.glyph === b.glyph);
}

/** Starts placing p, or stops if p is already being placed (or is null). */
export function setPlacing(p: Placing): void {
  state.placing = samePlacing(state.placing, p) ? null : p;
  emit("placing");
}

/** Marks the active tool and the sheet's cursor. */
export function showPlacing(): void {
  byId("sheet").classList.toggle("placing", state.placing !== null);
  for (const b of all<HTMLButtonElement>("#glyph-buttons button")) {
    b.classList.toggle("active", state.placing?.kind === "glyph" && state.placing.glyph === b.dataset.id);
  }
  for (const b of all<HTMLButtonElement>(".tools button")) {
    b.classList.toggle("active", state.placing !== null && state.placing.kind === b.dataset.kind);
  }
}

export function initPalette(): void {
  byId("glyph-buttons").replaceChildren(...state.glyphTypes.map((t) => {
    const button = h("button", { type: "button", "data-id": t.id, title: t.name },
      h("span", { class: "sym" }, t.symbol),
      h("span", { class: "note" }, `${t.name} · ${t.note}`));
    button.addEventListener("click", () => setPlacing({ kind: "glyph", glyph: t.id }));
    return button;
  }));
  for (const b of all<HTMLButtonElement>(".tools button")) {
    const kind = b.dataset.kind;
    if (kind === "joint" || kind === "output" || kind === "battery" || kind === "connect" || kind === "tuner") b.addEventListener("click", () => setPlacing({ kind }));
  }
}
