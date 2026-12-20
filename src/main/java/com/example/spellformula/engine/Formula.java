package com.example.spellformula.engine;

import com.google.gson.annotations.SerializedName;
import java.util.List;

/**
 * A formula on a 2D sheet: one battery, points (nodes) and straight lines between them.
 *
 * <p>Lines refer to nodes by index; {@link #BATTERY} (-1) is the battery. A node with one line is
 * an open end: a dead end if it is a glyph, an output if it is an output. Points not joined to the
 * battery form separate paths, which have no battery of their own.
 */
public record Formula(String name, Battery battery, List<Node> nodes, List<Line> lines) {

    /** The index lines use for the battery. */
    public static final int BATTERY = -1;

    public Formula {
        battery = battery == null ? new Battery(0, 0) : battery;
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    public enum Kind {
        /** A glyph: draws the wave toward its note. */
        @SerializedName("glyph") GLYPH,
        /** A plain point: a junction, a bend, or the free start of a separate path. */
        @SerializedName("joint") JOINT,
        /** Where a path ends on a line, so the formula's vibration leaves it. */
        @SerializedName("output") OUTPUT
    }

    /** A point on the sheet. Type and size apply to glyphs only; size scales how strongly it draws. */
    public record Node(Kind kind, GlyphType type, double size, double x, double y) {

        public static Node glyph(GlyphType type, double size, double x, double y) {
            return new Node(Kind.GLYPH, type, size, x, y);
        }

        public static Node joint(double x, double y) {
            return new Node(Kind.JOINT, null, 0, x, y);
        }

        public static Node output(double x, double y) {
            return new Node(Kind.OUTPUT, null, 0, x, y);
        }

        public boolean isGlyph() {
            return kind == Kind.GLYPH;
        }
    }

    /** A straight line between two nodes (or a node and the battery). */
    public record Line(int from, int to) {}

    /** The formula's mana source. Its end of the line is held still. */
    public record Battery(double x, double y) {}

    public Formula withName(String newName) {
        return new Formula(newName, battery, nodes, lines);
    }
}
