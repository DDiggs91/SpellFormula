// Shapes of what the server sends. The formula types come from schema/formula.schema.json.

export type {
  BatteryNode,
  BoxObject,
  CylinderObject,
  FormulaObject,
  SphereObject,
  Formula,
  FormulaLine,
  FormulaNode,
  GlyphNode,
  GlyphType,
  Intent,
  JointNode,
  NodeId,
  OutputNode,
  Position,
} from "./generated/formula.js";

import type { Formula, GlyphType, Intent } from "./generated/formula.js";

/** One of the 12 glyphs (GET /api/glyphs). */
export interface GlyphInfo {
  id: GlyphType;
  symbol: string;
  name: string;
  note: string;
}

/** A vibration a piece could sound. */
export interface Candidate {
  hz: number;
  cents: number;
  note: string;
  centsOff: number;
  strength: number;
  share: number;
  hold: number;
  drive: number;
  loudness: number;
}

/** One connected piece of the formula: a battery's own piece, or a separate path. */
export interface PieceResult {
  index: number;
  /** The id of the battery whose circuit this piece is in. */
  source: string;
  battery: boolean;
  silent: boolean;
  hz: number | null;
  cents: number | null;
  note: string | null;
  centsOff: number | null;
  loudness: number | null;
  share: number | null;
  strength: number | null;
  glyphCount: number;
  outputCount: number;
  candidates: Candidate[];
}

export interface GlyphResult {
  /** The glyph's node id. */
  node: string;
  symbol: string;
  note: string;
  size: number;
  piece: number;
  influence: number | null;
  detuneCents: number | null;
  pushCents: number | null;
  /** The octave an octave tuner holds the glyph to (4 = C4 to B4), or null for none. */
  tunerOctave: number | null;
  /** Wear against a plain glyph (1). Reported only: wear is not modelled yet. */
  wear: number;
}

/** One line's result, in the same order as the formula's lines. */
export interface LineResult {
  from: string;
  to: string;
  length: number;
  piece: number;
  pushCents: number | null;
  wave: number[];
}

/** POST /api/simulate */
export interface Report {
  silent: boolean;
  resonanceHz: number | null;
  resonanceCents: number | null;
  resonanceNote: string | null;
  resonanceCentsOff: number | null;
  pieces: PieceResult[];
  glyphs: GlyphResult[];
  lines: LineResult[];
  notes: string[];
  /** The grades, when the formula has an intent; otherwise null. */
  evaluation: Evaluation | null;
}

/** How one intended note came out. piece and the rest are missing when no piece sounds it (points 0). */
export interface NoteGrade {
  intended: string;
  piece?: number;
  sounded?: string;
  centsOff?: number;
  loudness?: number;
  points: number;
}

/** graded: earns points 0 to 1; reported: shown with no target; not modelled: can't be measured yet. */
export type MeasureStatus = "graded" | "reported" | "not modelled";

export interface Measure {
  name: string;
  status: MeasureStatus;
  value?: number;
  target?: number;
  points?: number;
  detail?: string;
}

/** The grades for one circuit (battery) against the formula's intent. */
export interface CircuitGrades {
  battery: string;
  notes: NoteGrade[];
  measures: Measure[];
}

export interface Evaluation {
  intent: Intent;
  circuits: CircuitGrades[];
}

/** One physics constant (GET/PUT /api/settings). */
export interface SettingRow {
  key: string;
  value: number;
  defaultValue: number;
  description: string;
}

/** A saved formula (GET /api/formulas). formula is null if the file is unreadable. */
export interface SavedFormula {
  name: string;
  formula: Formula | null;
  error: string | null;
  /** Filled in by the Compare tab, which simulates each formula itself. */
  report?: Report;
}

/** Every error response. */
export interface ApiErrorBody {
  error: string;
  problems?: string[];
}

/** An entry of examples/index.json. */
export interface ExampleEntry {
  file: string;
  label: string;
  /** Heading it is listed under, if any. */
  group?: string;
}
