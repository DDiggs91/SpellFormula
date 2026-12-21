// The workbench's shared state. Modules change it, then emit an event (see events.ts).

import type { Formula, GlyphInfo, GlyphType, Report, SavedFormula, SettingRow } from "./types.js";
import { emptyFormula } from "./formula.js";

/** What is selected: a node (the battery is one) by id, a line by index, or nothing. */
export type Selection = { t: "node"; id: string } | { t: "line"; index: number } | null;

/** The piece a click on the sheet places, if any. */
export type Placing = { kind: "glyph"; glyph: GlyphType } | { kind: "joint" } | { kind: "output" } | { kind: "battery" } | { kind: "connect" } | { kind: "tuner" } | null;

export interface View {
  /** Pixels per board unit. */
  scale: number;
  /** Screen position of the board's origin. */
  ox: number;
  oy: number;
}

export const state = {
  formula: emptyFormula() as Formula,
  glyphTypes: [] as GlyphInfo[],
  report: null as Report | null,
  /** Why the last simulation failed: the summary, then each problem. */
  reportError: null as string[] | null,
  selected: null as Selection,
  placing: null as Placing,
  view: { scale: 60, ox: 120, oy: 260 } as View,
  /** The object whose unfolded surface the sheet shows, by id, or null for the top-down view. */
  surface: null as string | null,
  /** True while the 3D view shows instead of the flat sheet. */
  threeD: false,
  saved: [] as SavedFormula[],
  baseline: null as string | null,
  settings: [] as SettingRow[],
};

export function glyphInfo(id: GlyphType): GlyphInfo | undefined {
  return state.glyphTypes.find((t) => t.id === id);
}

export function isSelectedNode(id: string): boolean {
  return state.selected?.t === "node" && state.selected.id === id;
}

export function isSelectedLine(index: number): boolean {
  return state.selected?.t === "line" && state.selected.index === index;
}
