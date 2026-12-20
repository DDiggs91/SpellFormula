package com.example.spellformula.engine;

import java.util.List;

/**
 * A formula on a 2D sheet: one battery feeding a single chain of glyphs. Lines join the battery to
 * the first glyph and each glyph to the next, in list order.
 */
public record Formula(String name, Battery battery, List<Glyph> glyphs) {

    public Formula {
        glyphs = glyphs == null ? List.of() : List.copyOf(glyphs);
    }

    /** A glyph on the sheet. Size scales how loud it is, how much it draws and how much wear it takes. */
    public record Glyph(GlyphType type, double x, double y, double size) {}

    /**
     * The formula's single mana source.
     *
     * @param capacity processed mana it holds when full
     * @param outputRate most processed mana it can supply per second
     * @param leakRate fraction of its capacity lost to raw per second while it holds mana
     */
    public record Battery(double x, double y, double capacity, double outputRate, double leakRate) {}
}
