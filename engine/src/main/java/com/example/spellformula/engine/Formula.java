package com.example.spellformula.engine;

import java.util.List;

/**
 * A formula in 3D space, as the simulator sees it: one battery, points (nodes) and lines between
 * them, straight or following a curved surface. Build one from the JSON format with {@code FormulaFormat.toFormula}.
 *
 * <p>Lines refer to nodes by index; {@link #BATTERY} (-1) is the battery. A node with one line is
 * an open end: a dead end if it is a glyph, an output if it is an output. Points not joined to the
 * battery form separate paths, which have no battery of their own.
 */
public record Formula(String name, Battery battery, List<Node> nodes, List<Line> lines) {

    /** The index lines use for the battery. */
    public static final int BATTERY = -1;

    public Formula {
        battery = battery == null ? new Battery("battery", 0, 0, 0) : battery;
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    public enum Kind {
        /** A glyph: draws the wave toward its note. */
        GLYPH,
        /** A plain point: a junction, a bend, or the free start of a separate path. */
        JOINT,
        /** Where a path ends on a line, so the formula's vibration leaves it. */
        OUTPUT
    }

    /**
     * A point in space (z = 0 is the flat sheet). The id is the one in the JSON format, used in messages and results. Type
     * and size apply to glyphs only; size scales how strongly it draws. tunerOctave is the octave an octave
     * tuner holds the glyph to (4 = C4 to B4), or null for a glyph with no tuner.
     */
    public record Node(String id, Kind kind, GlyphType type, double size, Integer tunerOctave, double x, double y, double z) {

        /** A point on the flat sheet (z = 0). */
        public Node(String id, Kind kind, GlyphType type, double size, Integer tunerOctave, double x, double y) {
            this(id, kind, type, size, tunerOctave, x, y, 0);
        }

        public Node(String id, Kind kind, GlyphType type, double size, double x, double y) {
            this(id, kind, type, size, null, x, y);
        }

        public static Node glyph(String id, GlyphType type, double size, double x, double y) {
            return new Node(id, Kind.GLYPH, type, size, x, y);
        }

        /** A glyph wrapped in an octave tuner (tunerOctave null for none). */
        public static Node glyph(String id, GlyphType type, double size, Integer tunerOctave, double x, double y) {
            return new Node(id, Kind.GLYPH, type, size, tunerOctave, x, y);
        }

        public static Node joint(String id, double x, double y) {
            return new Node(id, Kind.JOINT, null, 0, x, y);
        }

        public static Node output(String id, double x, double y) {
            return new Node(id, Kind.OUTPUT, null, 0, x, y);
        }

        public boolean isGlyph() {
            return kind == Kind.GLYPH;
        }
    }

    /**
     * A line between two nodes (or a node and the battery): straight when curve is null, otherwise
     * following the curved surface it is carved on.
     */
    public record Line(int from, int to, Curve curve) {

        /** A straight line. */
        public Line(int from, int to) {
            this(from, to, null);
        }
    }

    /** The formula's mana source. Its end of the line is held still. */
    public record Battery(String id, double x, double y, double z) {

        /** A battery on the flat sheet (z = 0). */
        public Battery(String id, double x, double y) {
            this(id, x, y, 0);
        }
    }

    public Formula withName(String newName) {
        return new Formula(newName, battery, nodes, lines);
    }
}
