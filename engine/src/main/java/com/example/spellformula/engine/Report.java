package com.example.spellformula.engine;

import java.util.List;

/**
 * Everything the simulator works out about a formula. Pitches are in Hz and in cents from A4. Lines
 * are listed in the formula's order; glyphs and lines name their nodes by id.
 *
 * <p>A formula splits into pieces: connected sets of lines. Piece 0 is the battery's; the others
 * are separate paths. A board with several batteries lists each battery's piece followed by its
 * separate paths, and the resonance fields below describe the first battery. Each piece sounds one vibration, so separate paths can make a chord.
 *
 * @param silent true when the battery's piece has no vibration the battery can drive
 * @param resonanceHz the battery piece's pitch (null when silent); the other pieces are in pieces
 */
public record Report(
        boolean silent,
        Double resonanceHz,
        Double resonanceCents,
        String resonanceNote,
        Double resonanceCentsOff,
        List<PieceResult> pieces,
        List<GlyphResult> glyphs,
        List<LineResult> lines,
        List<String> notes) {

    /**
     * One connected piece of the formula.
     *
     * @param source the id of the battery whose circuit this piece is in
     * @param battery true for the battery's piece
     * @param silent true when no vibration the battery drives reaches this piece
     * @param loudness how much hum this piece settles at, in the chosen vibration: share × d / (d + hum.leak),
     *     where d is its drive (the battery pumps it in, and it leaks back to raw mana)
     * @param strength share × hold of the chosen vibration; the highest strength is the one it sounds
     * @param candidates the strongest vibrations, best first (the first is the one it sounds)
     */
    public record PieceResult(
            int index,
            String source,
            boolean battery,
            boolean silent,
            Double hz,
            Double cents,
            String note,
            Double centsOff,
            Double loudness,
            Double share,
            Double strength,
            int glyphCount,
            int outputCount,
            List<Candidate> candidates) {}

    /**
     * A vibration a piece could sound.
     *
     * @param share fraction of the vibration's energy in this piece
     * @param hold how well the piece's glyphs hold it (sum of size × influence × closeness to their note)
     * @param strength share × hold
     * @param drive how hard the battery pumps the vibration as a whole, against the best-driven vibration (1)
     * @param loudness share × drive / (drive + hum.leak)
     */
    public record Candidate(
            double hz, double cents, String note, double centsOff, double strength, double share, double hold,
            double drive, double loudness) {}

    /**
     * @param node the id of the glyph's node
     * @param piece the piece it belongs to
     * @param influence its height in the piece's vibration, squared, with the piece's highest point = 1
     *     (null when the piece is silent)
     * @param detuneCents the piece's pitch minus the nearest octave of the glyph's own note; for a tuned glyph,
     *     minus its note in the tuner's octave (beyond ±600 when the pitch is outside that octave)
     * @param pushCents how far a bigger glyph moves its piece's pitch: cents per unit of relative size
     *     (d cents / d ln size). Positive raises it.
     * @param tunerOctave the octave an octave tuner holds the glyph to (4 = C4 to B4), or null for none
     * @param wear the glyph's wear against a plain glyph (1); a tuner costs {@code tuner.wear}. Wear is not
     *     modelled yet, so this is only reported
     */
    public record GlyphResult(
            String node,
            String symbol,
            String note,
            double size,
            int piece,
            Double influence,
            Double detuneCents,
            Double pushCents,
            Integer tunerOctave,
            double wear) {}

    /**
     * @param from the id of the node it starts at (the battery's id if it starts at the battery)
     * @param to the id of the node it ends at
     * @param pushCents how far a longer line moves its piece's pitch: cents per unit of relative length
     *     (d cents / d ln length), with everything else held in place
     * @param wave the line's height at evenly spaced points from its start to its end, in the piece's
     *     vibration, with the piece's highest point = 1 (empty when the piece is silent)
     */
    public record LineResult(
            String from, String to, double length, int piece, Double pushCents, List<Double> wave) {}
}
