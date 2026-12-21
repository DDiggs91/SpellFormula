// The view picker (top-down, or an object's unfolded surface) and the buttons that add an object.

import { all, byId, h } from "../dom.js";
import { emit } from "../events.js";
import { projection, viewName } from "../sheet/surface.js";
import { showMode } from "../sheet/mode.js";
import { fitView } from "../sheet/view.js";
import { state } from "../state.js";
import type { FormulaObject } from "../types.js";

type Kind = "plate" | "cube" | "staff" | "sphere";

/** A new object of this kind, centred at (x, 0, 0). Sizes are edited in the Formula JSON box. */
function make(kind: Kind, id: string, x: number): FormulaObject {
  const position = { x, y: 0, z: 0 };
  switch (kind) {
    case "plate": return { id, shape: "box", position, width: 6, height: 4, depth: 1 };
    case "cube": return { id, shape: "box", position, width: 3, height: 3, depth: 3 };
    case "staff": return { id, shape: "cylinder", position, radius: 1, length: 8, axis: "x" };
    case "sphere": return { id, shape: "sphere", position, radius: 2 };
  }
}

/** How far right of everything on the board a new object of this half-width goes. */
function freeX(halfWidth: number): number {
  const f = state.formula;
  const xs = [
    ...f.nodes.map((n) => n.position.x),
    ...(f.objects ?? []).map((o) => o.position.x + (o.shape === "box" ? o.width / 2 : o.shape === "cylinder" && o.axis === "x" ? o.length / 2 : o.radius)),
  ];
  return xs.length ? Math.ceil(Math.max(...xs)) + 2 + halfWidth : 0;
}

function addObject(kind: Kind): void {
  const f = state.formula;
  let id: string = kind;
  for (let i = 2; f.objects?.some((o) => o.id === id); i++) id = `${kind}${i}`;
  const half = kind === "plate" ? 3 : kind === "cube" ? 1.5 : kind === "staff" ? 4 : 2;
  (f.objects ??= []).push(make(kind, id, freeX(half)));
  state.surface = id;
  state.threeD = false;
  void showMode();
  emit("formula", {});
  fitView();
}

/** Rebuilds the view picker from the formula's objects; falls back to top-down if the object is gone. */
export function refreshSurfaces(): void {
  const select = byId<HTMLSelectElement>("surface");
  const objects = state.formula.objects ?? [];
  if (!objects.some((o) => o.id === state.surface)) state.surface = null;
  const flat = !state.threeD;
  select.replaceChildren(
    h("option", { value: "top", selected: flat && state.surface === null }, "Top-down"),
    ...objects.map((o) => h("option", { value: `object:${o.id}`, selected: flat && o.id === state.surface }, viewName(o))),
    h("option", { value: "3d", selected: state.threeD }, "3D"),
  );
  const object = projection().object;
  byId("surface-hint").textContent = state.threeD
    ? "3D: drag to turn, right-drag to pan, scroll to zoom. With a piece picked, click a surface (or the sheet) to place it; drag a point to slide it along its surface, or level if it is not on an object."
    : object
      ? "Click on the unfolded surface to place a point on it. Dashed edges are seams: each pair is one line on the object." + offSurface(object.id)
      : "";
}

/** Names the points this view can't show (they aren't on the object), and which of its points they join. */
function offSurface(id: string): string {
  const f = state.formula;
  const off = f.nodes.filter((n) => n.on !== id);
  if (off.length === 0) return "";
  const onIds = new Set(f.nodes.filter((n) => n.on === id).map((n) => n.id));
  const names = off.map((n) => {
    const joined = f.lines.flatMap((l) => l.from === n.id && onIds.has(l.to) ? [l.to] : l.to === n.id && onIds.has(l.from) ? [l.from] : []);
    return joined.length ? `${n.id} (joined to ${joined.join(", ")})` : n.id;
  });
  return ` Not on this object, so shown only in Top-down: ${names.join(", ")}.`;
}

export function initObjects(): void {
  const select = byId<HTMLSelectElement>("surface");
  select.addEventListener("change", () => {
    state.threeD = select.value === "3d";
    if (!state.threeD) state.surface = select.value.startsWith("object:") ? select.value.slice("object:".length) : null;
    refreshSurfaces();
    void showMode().then(() => { if (!state.threeD) fitView(); });
  });
  for (const b of all<HTMLButtonElement>(".add-object button")) {
    b.addEventListener("click", () => addObject(b.dataset.kind as Kind));
  }
}
