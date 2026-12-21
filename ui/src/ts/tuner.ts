// The octave tuner: which octaves a glyph can be held to, their pitches, and the one to start with.

import { state } from "./state.js";
import type { GlyphNode, GlyphType } from "./types.js";

/** The octaves a tuner can hold a glyph to (the schema allows 0 to 8). */
export const OCTAVES = [0, 1, 2, 3, 4, 5, 6, 7, 8];

/** The glyph's note in an octave, in Hz (A4 = 440, equal temperament). The glyphs run C to B in order. */
export function noteHz(glyph: GlyphType, octave: number): number {
  const semitone = Math.max(0, state.glyphTypes.findIndex((t) => t.id === glyph));
  return 440 * 2 ** ((12 * (octave + 1) + semitone - 69) / 12);
}

/** What its piece sounds now, in Hz, or null if it is silent or not simulated yet. */
export function soundingHz(node: GlyphNode): number | null {
  const r = state.report;
  const piece = r?.glyphs.find((g) => g.node === node.id)?.piece;
  return piece === undefined ? null : r?.pieces[piece]?.hz ?? null;
}

/** The octave to tune to at first: the one nearest what the glyph's piece sounds now, else 4. */
export function startingOctave(node: GlyphNode): number {
  const hz = soundingHz(node);
  if (hz === null || hz <= 0) return 4;
  let best = 4;
  for (const o of OCTAVES) {
    if (Math.abs(Math.log(hz / noteHz(node.glyph, o))) < Math.abs(Math.log(hz / noteHz(node.glyph, best)))) best = o;
  }
  return best;
}
