package com.example.spellformula.format;

import com.example.spellformula.engine.GlyphType;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * A formula in the JSON format defined by schema/formula.schema.json. Read and write it with
 * {@link FormulaFormat}, which checks it against the schema.
 *
 * <p>Nodes are points on a 3D board, named by id; lines join two nodes by id.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FormulaDocument(int schemaVersion, String name, List<Node> nodes, List<Line> lines, List<Body> objects,
        Intent intent) {

    /** The format version this code reads and writes. */
    public static final int SCHEMA_VERSION = 1;

    public FormulaDocument {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        lines = lines == null ? List.of() : List.copyOf(lines);
        objects = objects == null || objects.isEmpty() ? null : List.copyOf(objects);   // absent on a flat board
    }

    /** A formula with no objects. */
    public FormulaDocument(int schemaVersion, String name, List<Node> nodes, List<Line> lines, Intent intent) {
        this(schemaVersion, name, nodes, lines, null, intent);
    }

    /** A formula with no objects and no intent. */
    public FormulaDocument(int schemaVersion, String name, List<Node> nodes, List<Line> lines) {
        this(schemaVersion, name, nodes, lines, null, null);
    }

    /** The objects, or an empty list when there are none. */
    public List<Body> objectList() {
        return objects == null ? List.of() : objects;
    }

    public enum Kind {
        @JsonProperty("battery") BATTERY,
        @JsonProperty("glyph") GLYPH,
        @JsonProperty("joint") JOINT,
        @JsonProperty("output") OUTPUT
    }

    /**
     * A point on the board. glyph, size and tuner are set for glyphs only; tuner is optional. on is the id
     * of the object whose surface the point is on, or null.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Node(String id, Kind kind, GlyphType glyph, Double size, Tuner tuner, Position position, String on) {

        public Node(String id, Kind kind, GlyphType glyph, Double size, Tuner tuner, Position position) {
            this(id, kind, glyph, size, tuner, position, null);
        }

        public Node(String id, Kind kind, GlyphType glyph, Double size, Position position) {
            this(id, kind, glyph, size, null, position, null);
        }
    }

    public enum Shape {
        @JsonProperty("box") BOX,
        @JsonProperty("sphere") SPHERE,
        @JsonProperty("cylinder") CYLINDER
    }

    public enum Axis {
        @JsonProperty("x") X,
        @JsonProperty("y") Y,
        @JsonProperty("z") Z
    }

    /**
     * An object the formula is carved on, square to the axes, centred on position. A box has width, height
     * and depth (along x, y, z); a sphere a radius; a cylinder a radius, length and axis.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Body(String id, Shape shape, Position position, Double width, Double height, Double depth,
            Double radius, Double length, Axis axis) {

        public static Body box(String id, Position centre, double width, double height, double depth) {
            return new Body(id, Shape.BOX, centre, width, height, depth, null, null, null);
        }

        public static Body sphere(String id, Position centre, double radius) {
            return new Body(id, Shape.SPHERE, centre, null, null, null, radius, null, null);
        }

        public static Body cylinder(String id, Position centre, double radius, double length, Axis axis) {
            return new Body(id, Shape.CYLINDER, centre, null, null, null, radius, length, axis);
        }
    }

    /** An octave tuner wrapped around a glyph: it holds the glyph to one octave of its note (4 = C4 to B4). */
    public record Tuner(int octave) {}

    /** Board coordinates. z is the height above the board's plane. */
    public record Position(double x, double y, double z) {}

    /** A line between two nodes, by id: straight, or following the curved surface both ends are on. */
    public record Line(String from, String to) {}

    /**
     * What the formula is meant to do, so {@link Evaluator} can grade it. On a board with several
     * batteries it applies to each circuit. Only notes is required; targets that are not modelled yet
     * (efficiency, lifetime, battery output) are kept and reported as such.
     *
     * @param notes the notes it should sound, one per piece, such as "A4" or "C#" (any octave)
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Intent(List<String> notes, Double minLoudness, Double maxWidth, Double maxHeight,
            Double maxDepth, Double minEfficiency, Double minLifetimeHours, Double maxBatteryOutput) {

        public Intent {
            notes = notes == null ? List.of() : List.copyOf(notes);
        }

        public Intent(List<String> notes) {
            this(notes, null, null, null, null, null, null, null);
        }
    }

    public FormulaDocument withName(String newName) {
        return new FormulaDocument(schemaVersion, newName, nodes, lines, objects, intent);
    }
}
