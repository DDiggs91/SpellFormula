package com.example.spellformula.format;

import com.example.spellformula.engine.Physics;
import com.example.spellformula.engine.Report;
import com.example.spellformula.engine.Simulator;
import com.example.spellformula.format.FormulaDocument.Kind;
import com.example.spellformula.format.FormulaDocument.Line;
import com.example.spellformula.format.FormulaDocument.Node;
import com.example.spellformula.format.FormulaDocument.Position;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Simulates a whole document, which may hold several batteries as long as they cannot affect each
 * other.
 *
 * <p>The board is divided into circuits: one battery and everything joined to it by lines or by the
 * hum (lines closer than {@code link.reach}, directly or through other lines). Nothing passes between
 * circuits, so each is solved exactly as if it were alone. There is no rule yet for batteries that
 * share a circuit, so that is refused. A path out of reach of every battery is silent; it is listed
 * with the nearest one.
 */
public final class BoardSimulator {

    private BoardSimulator() {}

    public static Report simulate(FormulaDocument doc, Physics physics) {
        List<FormulaDocument> circuits = circuits(doc, physics);
        if (circuits.size() == 1) {
            return Simulator.simulate(FormulaFormat.toFormula(doc), physics);
        }
        List<Report> reports = new ArrayList<>();
        int firstPiece = 0;
        for (FormulaDocument circuit : circuits) {
            Report r = Simulator.simulate(FormulaFormat.toFormula(circuit), physics, firstPiece);
            firstPiece += r.pieces().size();
            reports.add(r);
        }
        return merge(doc, reports);
    }

    /** One document per battery, in the order the batteries appear. */
    static List<FormulaDocument> circuits(FormulaDocument doc, Physics physics) {
        FormulaFormat.checkBoard(doc);
        List<Node> nodes = doc.nodes();
        List<Integer> batteries = IntStream.range(0, nodes.size())
                .filter(i -> nodes.get(i).kind() == Kind.BATTERY).boxed().toList();
        if (batteries.size() == 1) {
            return List.of(doc);
        }
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < nodes.size(); i++) {
            index.put(nodes.get(i).id(), i);
        }
        int[] group = IntStream.range(0, nodes.size()).toArray();
        for (Line l : doc.lines()) {
            join(group, index.get(l.from()), index.get(l.to()));
        }
        double reach = Math.max(physics.get("link.reach"), physics.get("link.touch"));
        double[][] segments = doc.lines().stream().map(l -> {
            Position a = nodes.get(index.get(l.from())).position(), b = nodes.get(index.get(l.to())).position();
            return new double[] {a.x(), a.y(), b.x(), b.y()};
        }).toArray(double[][]::new);
        int[] lineNode = doc.lines().stream().mapToInt(l -> index.get(l.from())).toArray();
        for (int i = 0; i < segments.length; i++) {
            for (int j = 0; j < i; j++) {
                if (root(group, lineNode[i]) != root(group, lineNode[j])) {
                    double gap = distance(segments[i], segments[j]);
                    if (gap < reach || gap == 0) {
                        join(group, lineNode[i], lineNode[j]);
                    }
                }
            }
        }

        Map<Integer, Integer> circuitOf = new HashMap<>();   // group -> circuit
        List<String> problems = new ArrayList<>();
        for (int c = 0; c < batteries.size(); c++) {
            Integer other = circuitOf.putIfAbsent(root(group, batteries.get(c)), c);
            if (other != null) {
                problems.add("Batteries " + nodes.get(batteries.get(other)).id() + " and " + nodes.get(batteries.get(c)).id()
                        + " are joined by lines or by the hum: keep their lines at least " + reach + " apart");
            }
        }
        if (!problems.isEmpty()) {
            throw new FormulaFormatException("The simulator has no rule yet for batteries that affect each other", problems);
        }

        // Whatever no battery reaches is silent wherever it goes: list it with the nearest battery.
        int[] circuit = new int[nodes.size()];
        Map<Integer, Integer> nearest = new HashMap<>();
        for (int i = 0; i < nodes.size(); i++) {
            int g = root(group, i);
            Integer powered = circuitOf.get(g);
            circuit[i] = powered != null ? powered
                    : nearest.computeIfAbsent(g, k -> nearestCircuit(k, group, circuitOf, nodes, batteries, segments, lineNode));
        }
        return IntStream.range(0, batteries.size()).mapToObj(c -> new FormulaDocument(doc.schemaVersion(), doc.name(),
                IntStream.range(0, nodes.size()).filter(i -> circuit[i] == c).mapToObj(nodes::get).toList(),
                doc.lines().stream().filter(l -> circuit[index.get(l.from())] == c).toList(), doc.intent())).toList();
    }

    private static int nearestCircuit(int loose, int[] group, Map<Integer, Integer> circuitOf, List<Node> nodes,
            List<Integer> batteries, double[][] segments, int[] lineNode) {
        List<double[]> own = shapes(loose, group, nodes, segments, lineNode);
        int best = 0;
        double bestGap = Double.POSITIVE_INFINITY;
        for (int c = 0; c < batteries.size(); c++) {
            for (double[] theirs : shapes(root(group, batteries.get(c)), group, nodes, segments, lineNode)) {
                for (double[] mine : own) {
                    double gap = distance(mine, theirs);
                    if (gap < bestGap) {
                        bestGap = gap;
                        best = c;
                    }
                }
            }
        }
        return best;
    }

    /** A group's lines and points, as segments (a point is a segment with no length). */
    private static List<double[]> shapes(int g, int[] group, List<Node> nodes, double[][] segments, int[] lineNode) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < segments.length; i++) {
            if (root(group, lineNode[i]) == g) out.add(segments[i]);
        }
        for (int i = 0; i < nodes.size(); i++) {
            Position p = nodes.get(i).position();
            if (root(group, i) == g) out.add(new double[] {p.x(), p.y(), p.x(), p.y()});
        }
        return out;
    }

    /** One report for the board, with glyphs and lines back in the document's order. */
    private static Report merge(FormulaDocument doc, List<Report> reports) {
        Map<String, Report.GlyphResult> glyphs = reports.stream().flatMap(r -> r.glyphs().stream())
                .collect(Collectors.toMap(Report.GlyphResult::node, g -> g));
        Map<Line, Report.LineResult> lines = reports.stream().flatMap(r -> r.lines().stream())
                .collect(Collectors.toMap(l -> new Line(l.from(), l.to()), l -> l));
        // A note every circuit repeats is about the simulator, not the circuit.
        Set<String> shared = new LinkedHashSet<>(reports.getFirst().notes());
        reports.forEach(r -> shared.retainAll(Set.copyOf(r.notes())));
        List<String> notes = new ArrayList<>();
        for (Report r : reports) {
            String battery = r.pieces().getFirst().source();
            r.notes().stream().filter(n -> !shared.contains(n)).forEach(n -> notes.add(battery + ": " + n));
        }
        notes.addAll(shared);
        Report first = reports.getFirst();
        return new Report(first.silent(), first.resonanceHz(), first.resonanceCents(), first.resonanceNote(),
                first.resonanceCentsOff(),
                reports.stream().flatMap(r -> r.pieces().stream()).toList(),
                doc.nodes().stream().filter(n -> n.kind() == Kind.GLYPH).map(n -> glyphs.get(n.id())).toList(),
                doc.lines().stream().map(lines::get).toList(),
                notes);
    }

    // ---------- geometry and grouping

    private static void join(int[] group, int a, int b) {
        group[root(group, a)] = root(group, b);
    }

    private static int root(int[] group, int i) {
        while (group[i] != i) {
            i = group[i];
        }
        return i;
    }

    /** The shortest distance between two segments {x1, y1, x2, y2}. */
    static double distance(double[] a, double[] b) {
        if (cross(a, b)) {
            return 0;
        }
        return Arrays.stream(new double[] {
            toSegment(a[0], a[1], b), toSegment(a[2], a[3], b), toSegment(b[0], b[1], a), toSegment(b[2], b[3], a)
        }).min().getAsDouble();
    }

    /** True when the segments cross at a point inside both; other contact shows up as an end at distance 0. */
    private static boolean cross(double[] a, double[] b) {
        return side(a, b[0], b[1]) * side(a, b[2], b[3]) < 0 && side(b, a[0], a[1]) * side(b, a[2], a[3]) < 0;
    }

    private static double side(double[] s, double x, double y) {
        return Math.signum((s[2] - s[0]) * (y - s[1]) - (s[3] - s[1]) * (x - s[0]));
    }

    private static double toSegment(double x, double y, double[] s) {
        double dx = s[2] - s[0], dy = s[3] - s[1], length2 = dx * dx + dy * dy;
        double t = length2 == 0 ? 0 : Math.clamp(((x - s[0]) * dx + (y - s[1]) * dy) / length2, 0, 1);
        return Math.hypot(x - s[0] - t * dx, y - s[1] - t * dy);
    }
}
