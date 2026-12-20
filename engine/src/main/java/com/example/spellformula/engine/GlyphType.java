package com.example.spellformula.engine;

/** The 12 foundational glyphs, as listed in bible/02-resonance.md. */
public enum GlyphType {
    ALPHA("α", "alpha", Note.C),
    BETA("β", "beta", Note.C_SHARP),
    GAMMA("Γ", "Gamma", Note.D),
    DELTA("Δ", "Delta", Note.D_SHARP),
    ETA("Η", "Eta", Note.E),
    LAMBDA("λ", "lambda", Note.F),
    MU("μ", "mu", Note.F_SHARP),
    PI("π", "pi", Note.G),
    SIGMA("Σ", "Sigma", Note.G_SHARP),
    UPSILON("υ", "upsilon", Note.A),
    PHI("φ", "phi", Note.A_SHARP),
    CHI("χ", "chi", Note.B);

    private final String symbol;
    private final String displayName;
    private final Note note;

    GlyphType(String symbol, String displayName, Note note) {
        this.symbol = symbol;
        this.displayName = displayName;
        this.note = note;
    }

    public String symbol() {
        return symbol;
    }

    public String displayName() {
        return displayName;
    }

    public Note note() {
        return note;
    }
}
