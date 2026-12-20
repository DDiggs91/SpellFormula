package com.example.spellformula.format;

import com.example.spellformula.engine.Formula;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Reads, checks and writes formulas in the JSON format of schema/formula.schema.json.
 *
 * <p>Checks come in three layers:
 * <ol>
 *   <li>{@link #read}: the JSON must match the schema, ids must be unique and every line must name
 *       nodes that exist.
 *   <li>{@link #checkBoard}: limits of the current simulator, which the schema itself does not
 *       impose: at least one battery, and every z is 0 (the board is flat for now). {@link
 *       BoardSimulator} then divides the board into circuits of one battery each, and {@link
 *       #toFormula} converts each circuit.
 *   <li>The simulator's own checks on the layout (crossing lines, splits of more than 3, ...).
 * </ol>
 */
public final class FormulaFormat {

    /** Where the schema is on the classpath. */
    public static final String SCHEMA_RESOURCE = "/schema/formula.schema.json";

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final JsonMapper PRETTY = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
    private static final String SCHEMA_TEXT = loadSchemaText();
    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
    private static final JsonNode SCHEMA_NODE = MAPPER.readTree(SCHEMA_TEXT);
    private static final Schema SCHEMA = REGISTRY.getSchema(SCHEMA_NODE);
    private static final Map<String, Schema> NODE_SCHEMAS = new HashMap<>();

    private FormulaFormat() {}

    /** The schema itself, as JSON text. */
    public static String schemaText() {
        return SCHEMA_TEXT;
    }

    /** Parses and checks a formula document (layer 1). */
    public static FormulaDocument read(String json) {
        JsonNode tree;
        try {
            tree = MAPPER.readTree(json == null ? "" : json);
        } catch (JacksonException e) {
            throw new FormulaFormatException("Not valid JSON", List.of(e.getOriginalMessage()));
        }
        if (tree == null || tree.isMissingNode()) {
            throw new FormulaFormatException("Send a formula");
        }
        return read(tree);
    }

    /** Checks an already parsed formula document (layer 1). */
    public static FormulaDocument read(JsonNode tree) {
        List<String> problems = schemaProblems(tree);
        if (!problems.isEmpty()) {
            throw new FormulaFormatException("The formula does not match the schema", problems);
        }
        FormulaDocument doc = MAPPER.treeToValue(tree, FormulaDocument.class);
        checkReferences(doc);
        return doc;
    }

    /** The document as indented JSON. */
    public static String write(FormulaDocument doc) {
        return PRETTY.writeValueAsString(doc) + "\n";
    }

    /** Refuses what the simulator cannot run yet, wherever it is on the board (layer 2). */
    public static void checkBoard(FormulaDocument doc) {
        List<String> problems = new ArrayList<>();
        if (batteries(doc).isEmpty()) {
            problems.add("The simulator needs at least one battery");
        }
        for (FormulaDocument.Node n : doc.nodes()) {
            if (n.position().z() != 0) {
                problems.add("Node " + n.id() + " is at z = " + n.position().z() + ": every z must be 0 for now");
            }
        }
        if (!problems.isEmpty()) {
            throw new FormulaFormatException("The simulator cannot run this formula yet", problems);
        }
    }

    private static List<FormulaDocument.Node> batteries(FormulaDocument doc) {
        return doc.nodes().stream().filter(n -> n.kind() == FormulaDocument.Kind.BATTERY).toList();
    }

    /** Converts a checked document with a single battery to the simulator's model. */
    public static Formula toFormula(FormulaDocument doc) {
        checkBoard(doc);
        List<FormulaDocument.Node> batteries = batteries(doc);
        if (batteries.size() != 1) {
            throw new FormulaFormatException("A circuit has exactly one battery; this one has " + batteries.size());
        }
        FormulaDocument.Node battery = batteries.getFirst();
        Map<String, Integer> index = new HashMap<>();
        index.put(battery.id(), Formula.BATTERY);
        List<Formula.Node> nodes = new ArrayList<>();
        for (FormulaDocument.Node n : doc.nodes()) {
            if (n == battery) {
                continue;
            }
            index.put(n.id(), nodes.size());
            double x = n.position().x(), y = n.position().y();
            nodes.add(switch (n.kind()) {
                case GLYPH -> Formula.Node.glyph(n.id(), n.glyph(), n.size(), n.tuner() == null ? null : n.tuner().octave(), x, y);
                case JOINT -> Formula.Node.joint(n.id(), x, y);
                case OUTPUT -> Formula.Node.output(n.id(), x, y);
                case BATTERY -> throw new IllegalStateException("Second battery");
            });
        }
        List<Formula.Line> lines = doc.lines().stream()
                .map(l -> new Formula.Line(index.get(l.from()), index.get(l.to())))
                .toList();
        Formula.Battery bat = new Formula.Battery(battery.id(), battery.position().x(), battery.position().y());
        return new Formula(doc.name(), bat, nodes, lines);
    }

    // ---------- checks

    private static List<String> schemaProblems(JsonNode tree) {
        List<Error> errors = SCHEMA.validate(tree);
        if (errors.isEmpty()) {
            return List.of();
        }
        // A node that breaks the schema fails every branch of the oneOf, which buries the real
        // problem. Where its kind is known, check it against that kind's schema alone instead.
        Set<String> problems = new LinkedHashSet<>();
        Set<String> explained = new HashSet<>();
        JsonNode nodes = tree.path("nodes");
        for (int i = 0; i < nodes.size(); i++) {
            JsonNode node = nodes.get(i);
            Schema kindSchema = nodeSchema(node.path("kind").asString(""));
            if (kindSchema == null) {
                continue;
            }
            String where = "/nodes/" + i;
            explained.add(where);
            for (Error e : kindSchema.validate(node)) {
                problems.add(describe(where, e));
            }
        }
        for (Error e : errors) {
            String at = e.getInstanceLocation().toString();
            if (explained.stream().noneMatch(p -> at.equals(p) || at.startsWith(p + "/"))) {
                problems.add(describe("", e));
            }
        }
        return List.copyOf(problems);
    }

    /** "location: message", with the location as a JSON Pointer such as /nodes/3/size. */
    private static String describe(String prefix, Error e) {
        String at = prefix + e.getInstanceLocation();
        return (at.isEmpty() ? "(top level)" : at) + ": " + e.getMessage();
    }

    /** The schema for one kind of node, or null if there is no such kind. */
    private static synchronized Schema nodeSchema(String kind) {
        String def = kind + "Node";
        if (!SCHEMA_NODE.path("$defs").has(def)) {
            return null;
        }
        return NODE_SCHEMAS.computeIfAbsent(def, d -> {
            ObjectNode sub = MAPPER.createObjectNode();
            sub.put("$schema", SCHEMA_NODE.path("$schema").asString());
            sub.set("$defs", SCHEMA_NODE.path("$defs"));
            sub.put("$ref", "#/$defs/" + d);
            return REGISTRY.getSchema(sub);
        });
    }

    private static void checkReferences(FormulaDocument doc) {
        List<String> problems = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (FormulaDocument.Node n : doc.nodes()) {
            if (!ids.add(n.id())) {
                problems.add("Two nodes have the id " + n.id());
            }
        }
        for (int i = 0; i < doc.lines().size(); i++) {
            FormulaDocument.Line l = doc.lines().get(i);
            for (String end : new String[] {l.from(), l.to()}) {
                if (!ids.contains(end)) {
                    problems.add("lines[" + i + "] refers to node " + end + ", which does not exist");
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new FormulaFormatException("The formula's ids do not match up", problems);
        }
    }

    private static String loadSchemaText() {
        try (InputStream in = Objects.requireNonNull(FormulaFormat.class.getResourceAsStream(SCHEMA_RESOURCE),
                "Missing " + SCHEMA_RESOURCE)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
