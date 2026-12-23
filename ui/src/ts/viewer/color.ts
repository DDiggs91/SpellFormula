// The artifact viewer's light: which color a pitch is, and how bright a loudness glows.

/** The hue C starts on, in degrees (OKLCH): red. The other notes follow in order round the wheel. */
const C_HUE = 25;
const LIGHTNESS = 0.74;
const CHROMA = 0.19;

/** Linear RGB, each 0 to 1. */
export type Rgb = [number, number, number];

/**
 * The color of a pitch, in cents from A4. The octave makes no difference, and a pitch between two notes
 * lies between their colors. The wheel is OKLCH, whose hues all look about equally bright, so that how
 * bright a groove looks says only how loud it is.
 */
export function pitchColor(cents: number): Rgb {
  const semitonesFromC = cents / 100 + 9;
  const hue = ((C_HUE + semitonesFromC * 30) * Math.PI) / 180;
  // Less chroma where the screen can't show it, rather than clipping, which would shift the hue.
  for (let chroma = CHROMA; ; chroma -= 0.005) {
    const rgb = oklab(LIGHTNESS, chroma * Math.cos(hue), chroma * Math.sin(hue));
    if (chroma <= 0 || rgb.every((v) => v >= -0.001 && v <= 1.001)) return rgb.map((v) => Math.min(1, Math.max(0, v))) as Rgb;
  }
}

function oklab(L: number, a: number, b: number): Rgb {
  const l = (L + 0.3963377774 * a + 0.2158037573 * b) ** 3;
  const m = (L - 0.1055613458 * a - 0.0638541728 * b) ** 3;
  const s = (L - 0.0894841775 * a - 1.291485548 * b) ** 3;
  return [
    4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
    -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
    -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
  ];
}

const NOTES = ["C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B"];

/** A note's name ("C♯", or "C#") as cents from A4, in some octave. */
export function noteCents(note: string): number {
  const k = NOTES.indexOf(note.replace("#", "♯"));
  if (k < 0) throw new Error(`Unknown note ${note}`);
  return (k - 9) * 100;
}

/**
 * How bright (0 to 1) a loudness glows. Loudness runs from below 0.01 to 1, so the scale is logarithmic:
 * 1 is full, 0.1 about two thirds, 0.01 a third. Anything powered at all is at least faintly lit.
 */
export function glow(loudness: number | null | undefined): number {
  if (!loudness || loudness < 1e-6) return 0;
  return 0.15 + 0.85 * Math.min(1, Math.max(0, 1 + Math.log10(loudness) / 2.6));
}
