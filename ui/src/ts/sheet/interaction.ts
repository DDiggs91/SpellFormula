// Mouse and keyboard on the sheet: place, select, drag, join, pan, zoom, delete.

import { emit } from "../events.js";
import { startingOctave } from "../tuner.js";
import { deleteNode, joinNodes, makeNode, nodeById, toggleLine } from "../formula.js";
import { setPlacing } from "../panels/palette.js";
import { type Selection, state } from "../state.js";
import type { Position } from "../types.js";
import { projection } from "./surface.js";
import { sheet, snap, toWorld, zoomAt } from "./view.js";

/** A press that has not been released yet. */
type Drag =
  | { kind: "pan"; startX: number; startY: number; ox: number; oy: number; moved: boolean }
  | { kind: "item"; target: NonNullable<Selection>; startX: number; startY: number; moved: boolean; shift: boolean };

let drag: Drag | null = null;

/** The point or line under the pointer, from the data attributes draw.ts sets. */
function hitTarget(evt: Event): Selection {
  const el = evt.target instanceof Element ? evt.target.closest("[data-node], [data-line]") : null;
  if (!el) return null;
  const node = el.getAttribute("data-node");
  if (node !== null) return { t: "node", id: node };
  return { t: "line", index: Number(el.getAttribute("data-line")) };
}

/** The node a new piece or line joins on to: the selected node, if any. */
function selectedNodeId(): string | null {
  return state.selected?.t === "node" ? state.selected.id : null;
}

function select(target: Selection): void {
  state.selected = target;
  emit("selection");
}

/** A place in space and the object it is on, if any. */
export type Spot = { position: Position; on?: string };

/**
 * A click on empty space (the sheet, or an object's surface at spot; null off any surface): places the
 * current piece there, joined on to the selected point. The tools that only change points deselect.
 */
export function clickSpace(spot: Spot | null): void {
  const p = state.placing;
  if (!p || p.kind === "connect" || p.kind === "tuner") {
    select(null);
    return;
  }
  if (!spot) return;
  const f = state.formula;
  const node = makeNode(f, p, spot.position, spot.on);
  f.nodes.push(node);
  // A battery starts a circuit of its own, so it never joins on to the selected point.
  const from = p.kind === "battery" ? null : selectedNodeId();
  if (from !== null && nodeById(f, from)) joinNodes(f, from, node.id);
  state.selected = { t: "node", id: node.id };
  emit("formula", {});
}

/**
 * A press on a point or line. The Tuner tool wraps or unwraps a glyph, the Connect tool joins the
 * selected point to this one, and a piece tool selects the point so the next piece joins on to it.
 * Returns false when the press may become a drag (or a plain click, see clickItem).
 */
export function pressItem(target: NonNullable<Selection>, shift: boolean): boolean {
  if (state.placing?.kind === "tuner") {
    const node = target.t === "node" ? nodeById(state.formula, target.id) : undefined;
    if (node?.kind === "glyph") {
      if (node.tuner) delete node.tuner;
      else node.tuner = { octave: startingOctave(node) };
      state.selected = target;
      emit("formula", {});
    } else {
      select(target);
    }
    return true;
  }
  if (state.placing?.kind === "connect" && target.t === "node") {
    const from = selectedNodeId();
    if (from !== null && from !== target.id) {
      toggleLine(state.formula, from, target.id);
      state.selected = target;
      emit("formula", {});
    } else {
      select(target);
    }
    return true;
  }
  if (state.placing && !shift && target.t === "node") {
    select(target);
    return true;
  }
  return false;
}

/** A press released without moving: selects it, or with shift joins (or unjoins) it to the selected point. */
export function clickItem(target: NonNullable<Selection>, shift: boolean): void {
  if (shift && target.t === "node") {
    const from = selectedNodeId();
    if (from !== null) toggleLine(state.formula, from, target.id);
    state.selected = target;
    emit("formula", {});
  } else {
    select(target);
  }
}

/** Moves a point being dragged. */
export function moveNode(id: string, spot: Spot): void {
  const node = nodeById(state.formula, id);
  if (!node) return;
  node.position = spot.position;
  state.selected = { t: "node", id };
  emit("formula", {});
}

function onPointerDown(evt: PointerEvent): void {
  const target = hitTarget(evt);
  const svg = sheet();
  if (target === null) {
    if (state.placing) {
      const [u, v] = toWorld(evt);
      clickSpace(projection().space(snap(u), snap(v)));
      return;
    }
    svg.setPointerCapture(evt.pointerId);
    drag = { kind: "pan", startX: evt.clientX, startY: evt.clientY, ox: state.view.ox, oy: state.view.oy, moved: false };
    return;
  }
  if (pressItem(target, evt.shiftKey)) return;
  svg.setPointerCapture(evt.pointerId);
  drag = { kind: "item", target, startX: evt.clientX, startY: evt.clientY, moved: false, shift: evt.shiftKey };
}

function onPointerMove(evt: PointerEvent): void {
  if (!drag) return;
  const dx = evt.clientX - drag.startX, dy = evt.clientY - drag.startY;
  if (Math.hypot(dx, dy) > 3) drag.moved = true;
  if (!drag.moved) return;
  if (drag.kind === "pan") {
    state.view.ox = drag.ox + dx;
    state.view.oy = drag.oy + dy;
    emit("view");
  } else if (drag.target.t === "node") {
    const node = nodeById(state.formula, drag.target.id);
    if (!node) return;
    const [u, v] = toWorld(evt);
    const spot = projection().space(snap(u), snap(v), node.position.z);
    if (spot) moveNode(node.id, spot);   // else keep it on the surface
  }
}

function onPointerUp(): void {
  if (drag && !drag.moved) {
    if (drag.kind === "item") clickItem(drag.target, drag.shift);
    else select(null);
  }
  drag = null;
}

function onWheel(evt: WheelEvent): void {
  evt.preventDefault();
  const r = sheet().getBoundingClientRect();
  zoomAt(evt.clientX - r.left, evt.clientY - r.top, evt.deltaY < 0 ? 1.15 : 1 / 1.15);
}

export function deleteSelected(): void {
  const sel = state.selected;
  if (!sel) return;
  if (sel.t === "line") state.formula.lines.splice(sel.index, 1);
  else deleteNode(state.formula, sel.id);
  state.selected = null;
  emit("formula", {});
}

function onKeyDown(evt: KeyboardEvent): void {
  const t = evt.target;
  if (t instanceof HTMLInputElement || t instanceof HTMLSelectElement || t instanceof HTMLTextAreaElement) return;
  if (evt.key === "Escape") {
    if (state.selected) select(null);
    else setPlacing(null);
  }
  if (evt.key === "Delete" || evt.key === "Backspace") deleteSelected();
}

export function initInteraction(): void {
  const svg = sheet();
  svg.addEventListener("pointerdown", onPointerDown);
  svg.addEventListener("pointermove", onPointerMove);
  svg.addEventListener("pointerup", onPointerUp);
  svg.addEventListener("wheel", onWheel, { passive: false });
  document.addEventListener("keydown", onKeyDown);
}
