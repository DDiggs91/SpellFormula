// Turning numbers into short text, and the colours that carry meaning.

/** A number to a few significant digits; "–" when missing. */
export function num(x: number | null | undefined, digits = 3): string {
  if (x === null || x === undefined || Number.isNaN(x)) return "–";
  const abs = Math.abs(x);
  if (abs !== 0 && (abs < 0.001 || abs >= 1e6)) return x.toExponential(2);
  return Number(x.toPrecision(digits)).toLocaleString();
}

/** Cents with a sign: "+3.2¢". */
export function cents(x: number | null | undefined): string {
  if (x === null || x === undefined) return "–";
  return (x >= 0 ? "+" : "") + x.toFixed(1) + "¢";
}

/** "440 Hz · A4 +0.0¢", or "silent". */
export function pitch(hz: number | null, note: string | null, off: number | null): string {
  return hz === null ? "silent" : `${num(hz, 5)} Hz · ${note ?? ""} ${cents(off)}`;
}

/** "1 glyph", "2 glyphs". */
export function plural(n: number, word: string): string {
  return `${n} ${word}${n === 1 ? "" : "s"}`;
}

/** Number of piece colours in base.css (.piece-0 …). */
const PIECE_COLOURS = 6;

/** The CSS class that colours things by piece. */
export function pieceClass(piece: number): string {
  return `piece-${piece % PIECE_COLOURS}`;
}

export function pieceName(piece: number): string {
  return piece === 0 ? "Battery piece" : `Path ${piece}`;
}

export function pieceShort(piece: number): string {
  return piece === 0 ? "BAT" : `P${piece}`;
}

/** Green when a glyph is on its note, through to red at 100 cents off. */
export function detuneColour(d: number | null | undefined): string {
  if (d === null || d === undefined) return "#9a968b";
  const hue = 130 * (1 - Math.min(1, Math.abs(d) / 100));
  return `hsl(${hue}, 55%, 42%)`;
}
