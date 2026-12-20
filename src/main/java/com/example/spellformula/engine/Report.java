package com.example.spellformula.engine;

import java.util.List;

/**
 * Everything the simulator works out about a formula. Durations are in seconds and rates in mana
 * per second. A null duration means "never" (nothing is being used up).
 *
 * @param silent true when no mana flows, so the formula has no hum
 * @param tension how strained the settled hum is: the root-mean-square pull, in cents, left over
 *     after the system settles
 */
public record Report(
        boolean silent,
        Double resonanceHz,
        Double resonanceCents,
        String resonanceNote,
        Double resonanceCentsOff,
        Double tension,
        double demand,
        double supply,
        double glyphWork,
        double lineLoss,
        double leftover,
        double leak,
        Double batteryLifeSeconds,
        Double patternLifeSeconds,
        Double runSeconds,
        Double manaOverRun,
        boolean conservationOk,
        double conservationError,
        List<GlyphResult> glyphs,
        List<LineResult> lines,
        List<String> notes) {

    /**
     * @param manaIn mana per second reaching the glyph
     * @param draw mana per second the glyph uses for its work
     * @param pull how strongly the glyph pulls its local hum (loudness × mana reaching it × glyph.pull)
     * @param detuneCents settled hum minus the nearest octave of the glyph's own note
     * @param pushCents how far this glyph moves the resonance: cents per unit of relative strength
     *     (positive raises it). Null when silent.
     */
    public record GlyphResult(
            int index,
            String symbol,
            String note,
            double size,
            double loudness,
            double manaIn,
            double draw,
            double pull,
            Double humHz,
            String humNote,
            Double humCentsOff,
            Double detuneCents,
            Double dissonance,
            double wearRate,
            Double lifeSeconds,
            Double pushCents) {}

    /**
     * @param from index of the glyph the line starts at, or -1 for the battery
     * @param coupling how strongly the line pulls the hums at its ends together (0 for the battery line)
     * @param pushCents how far this line moves the resonance, as for glyphs. Null when silent.
     */
    public record LineResult(
            int from, int to, double length, double flowIn, double flowOut, double loss, double coupling,
            Double pushCents) {}
}
