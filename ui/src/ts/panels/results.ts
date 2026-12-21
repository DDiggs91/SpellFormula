// The Results panel: what each piece sounds, the grades against the intent (if any), its candidates,
// and per-glyph and per-line numbers.

import { byId, h } from "../dom.js";
import {
  cents, detuneColour, hasCircuits, num, pieceClass, pieceName, pieceShort, pitch, plural, soundingByCircuit,
} from "../format.js";
import { lineLabel } from "../formula.js";
import { gradesSection } from "./grades.js";
import { state } from "../state.js";
import type { PieceResult, Report } from "../types.js";

function th(text: string, title?: string): HTMLElement {
  return h("th", { title }, text);
}

function table(cls: string | undefined, head: HTMLElement[], rows: HTMLElement[]): HTMLElement {
  return h("table", { class: cls }, h("thead", {}, h("tr", {}, ...head)), h("tbody", {}, ...rows));
}

function pieceSection(r: Report, p: PieceResult): HTMLElement {
  const facts = `${plural(p.glyphCount, "glyph")} · ${plural(p.outputCount, "output")}`
    + (p.silent ? "" : ` · loudness ${num(p.loudness, 2)}`);
  const heading = h("h3", { class: `piece-text ${pieceClass(p.index)}` }, pieceName(r, p), h("span", { class: "hint" }, facts));
  if (p.silent) return h("div", { class: "piece" }, heading, h("p", { class: "hint" }, "Silent"));

  const top = Math.max(1e-12, ...p.candidates.map((c) => c.strength));
  const rows = p.candidates.map((c, k) => {
    const bar = h("span", { class: "bar" });
    bar.style.width = `${(40 * c.strength) / top}px`;
    return h("tr", { class: k === 0 ? "chosen" : undefined },
      h("td", {}, k === 0 ? "★" : ""),
      h("td", {}, num(c.hz, 5)),
      h("td", {}, `${c.note} ${cents(c.centsOff)}`),
      h("td", {}, bar, c.strength.toFixed(3)),
      h("td", {}, num(c.loudness, 2)));
  });
  return h("div", { class: "piece" }, heading, table("cands",
    [th(""), th("Hz"), th("Note"), th("Strength", "share × hold: the strongest is the one it sounds"), th("Loud", "share × d / (d + leak): the battery pumps it in at drive d, and it leaks back to raw mana")],
    rows));
}

function glyphTable(r: Report): HTMLElement | null {
  if (!r.glyphs.length) return null;
  const rows = r.glyphs.map((g) => {
    const detune = h("td", {}, cents(g.detuneCents));
    detune.style.color = detuneColour(g.detuneCents);
    return h("tr", {},
      h("td", {}, `${g.node} ${g.symbol} ${g.note}${g.tunerOctave !== null ? g.tunerOctave : ""}${g.size !== 1 ? " ×" + num(g.size) : ""}`),
      h("td", { class: `piece-text ${pieceClass(g.piece)}` }, pieceShort(r, g.piece)),
      detune,
      h("td", {}, g.influence === null ? "–" : g.influence.toFixed(2)),
      h("td", {}, cents(g.pushCents)),
      h("td", {}, num(g.wear)));
  });
  return table(undefined, [th("Glyph"), th("Piece"), th("Detune", "Piece pitch minus the glyph's own note"),
    th("Infl.", "Height² in the vibration (highest point of the piece = 1)"),
    th("Push", "Cents the piece's pitch moves per +100% size"),
    th("Wear", "Wear against a plain glyph (1). An octave tuner adds wear. Reported only: wear is not modelled yet")], rows);
}

function lineTable(r: Report): HTMLElement | null {
  if (!r.lines.length) return null;
  const rows = r.lines.map((l) => h("tr", {},
    h("td", {}, lineLabel(l.from, l.to)),
    h("td", {}, num(l.length)),
    h("td", { class: `piece-text ${pieceClass(l.piece)}` }, pieceShort(r, l.piece)),
    h("td", {}, cents(l.pushCents))));
  return table("lines", [th("Line"), th("Length"), th("Piece"), th("Push", "Cents the piece's pitch moves per +100% length")], rows);
}

export function renderResults(): void {
  const body = byId("results-body");
  if (state.reportError) {
    body.replaceChildren(h("ul", { class: "problems" }, ...state.reportError.map((line) => h("li", {}, line))));
    return;
  }
  const r = state.report;
  if (!r) {
    body.replaceChildren();
    return;
  }
  const several = hasCircuits(r);
  const chords = soundingByCircuit(r).filter((pieces) => pieces.length > 1).map((pieces) =>
    h("p", {}, several ? `Chord ${pieces[0]?.source}: ` : "Chord: ", ...pieces.flatMap((p, i) => [i > 0 ? " · " : "",
      h("span", { class: `piece-text ${pieceClass(p.index)}` }, `${p.note} ${cents(p.centsOff)}`)])));
  const headline = several ? `${r.pieces.filter((p) => p.battery).length} separate circuits`
    : r.silent ? "Silent" : pitch(r.resonanceHz, r.resonanceNote, r.resonanceCentsOff);
  body.replaceChildren(...[
    h("p", { class: "big" }, headline),
    ...chords,
    gradesSection(r),
    ...r.pieces.map((p) => pieceSection(r, p)),
    glyphTable(r),
    lineTable(r),
    h("ul", { class: "notes" }, ...r.notes.map((n) => h("li", {}, n))),
  ].filter((el): el is HTMLElement => el !== null));
}
