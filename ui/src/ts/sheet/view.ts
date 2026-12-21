// Flat ↔ screen coordinates. The flat coordinates are the board seen from above, or an object's
// unfolded surface (see surface.ts).

import { byId, checked } from "../dom.js";
import { emit } from "../events.js";
import { vec } from "../geometry.js";
import { state } from "../state.js";
import { fit3d } from "./mode.js";
import { projection } from "./surface.js";

export const sheet = (): SVGSVGElement => byId<SVGSVGElement>("sheet");

export function toScreen(x: number, y: number): [number, number] {
  const { scale, ox, oy } = state.view;
  return [x * scale + ox, y * scale + oy];
}

export function toWorld(evt: { clientX: number; clientY: number }): [number, number] {
  const r = sheet().getBoundingClientRect();
  const { scale, ox, oy } = state.view;
  return [(evt.clientX - r.left - ox) / scale, (evt.clientY - r.top - oy) / scale];
}

/** Rounds to the grid when snapping is on, else to 3 decimals. */
export function snap(v: number): number {
  return checked("snap") ? Math.round(v * 4) / 4 : Math.round(v * 1000) / 1000;
}

/** Zooms by factor around a screen point. */
export function zoomAt(mx: number, my: number, factor: number): void {
  const v = state.view;
  const scale = Math.min(400, Math.max(10, v.scale * factor));
  v.ox = mx - ((mx - v.ox) * scale) / v.scale;
  v.oy = my - ((my - v.oy) * scale) / v.scale;
  v.scale = scale;
  emit("view");
}

/** Centres the view on the formula, or on the unfolded object. */
export function fitView(): void {
  if (state.threeD) {
    fit3d();
    return;
  }
  const proj = projection();
  const pts: [number, number][] = [];
  for (const o of proj.outline()) {
    if (o.kind === "rect") pts.push([o.x, o.y], [o.x + o.w, o.y + o.h]);
    else if (o.kind === "circle") pts.push([o.cx - o.r, o.cy - o.r], [o.cx + o.r, o.cy + o.r]);
  }
  for (const n of state.formula.nodes) {
    if (proj.object && n.on !== proj.object.id) continue;
    const flat = proj.flat(vec(n.position));
    if (flat) pts.push(flat);
  }
  if (!pts.length) pts.push([0, 0]);
  const xs = pts.map((p) => p[0]), ys = pts.map((p) => p[1]);
  const minX = Math.min(...xs) - 1, maxX = Math.max(...xs) + 1;
  const minY = Math.min(...ys) - 1.5, maxY = Math.max(...ys) + 1.5;
  const { width, height } = sheet().getBoundingClientRect();
  const scale = Math.min(200, Math.max(10, Math.min(width / (maxX - minX), height / (maxY - minY))));
  state.view = { scale, ox: width / 2 - ((minX + maxX) / 2) * scale, oy: height / 2 - ((minY + maxY) / 2) * scale };
  emit("view");
}
