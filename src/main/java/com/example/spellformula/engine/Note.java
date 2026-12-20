package com.example.spellformula.engine;

/**
 * The 12 notes of the Western chromatic scale, in equal temperament with A4 = 440 Hz.
 *
 * <p>Pitches are handled in cents relative to A4 (100 cents per semitone, 1200 per octave), since
 * musical distance is logarithmic.
 */
public enum Note {
    C("C", -9), C_SHARP("C♯", -8), D("D", -7), D_SHARP("D♯", -6), E("E", -5), F("F", -4),
    F_SHARP("F♯", -3), G("G", -2), G_SHARP("G♯", -1), A("A", 0), A_SHARP("A♯", 1), B("B", 2);

    public static final double A4_HZ = 440.0;
    public static final double OCTAVE = 1200.0;

    private final String label;
    private final int semitonesFromA4;

    Note(String label, int semitonesFromA4) {
        this.label = label;
        this.semitonesFromA4 = semitonesFromA4;
    }

    public String label() {
        return label;
    }

    /** This note in octave 4, in cents relative to A4. */
    public double cents() {
        return semitonesFromA4 * 100.0;
    }

    /** The octave of this note closest to the given pitch, in cents. */
    public double nearestOctave(double pitchCents) {
        return cents() + OCTAVE * Math.round((pitchCents - cents()) / OCTAVE);
    }

    public static double hz(double cents) {
        return A4_HZ * Math.pow(2, cents / OCTAVE);
    }

    public static double cents(double hz) {
        return OCTAVE * Math.log(hz / A4_HZ) / Math.log(2);
    }

    /** The note nearest to a pitch. */
    public static Note nearest(double pitchCents) {
        Note best = A;
        for (Note note : values()) {
            if (Math.abs(pitchCents - note.nearestOctave(pitchCents))
                    < Math.abs(pitchCents - best.nearestOctave(pitchCents))) {
                best = note;
            }
        }
        return best;
    }

    /** Scientific pitch name of the note nearest to a pitch, such as "A4". */
    public static String name(double pitchCents) {
        Note note = nearest(pitchCents);
        double octaveStart = note.nearestOctave(pitchCents) - note.cents();
        int octave = 4 + (int) Math.round(octaveStart / OCTAVE);
        return note.label + octave;
    }
}
