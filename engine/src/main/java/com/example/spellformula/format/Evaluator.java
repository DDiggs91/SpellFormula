package com.example.spellformula.format;

import com.example.spellformula.engine.Curve;
import com.example.spellformula.engine.Geometry;
import com.example.spellformula.engine.Note;
import com.example.spellformula.engine.Physics;
import com.example.spellformula.engine.Report;
import com.example.spellformula.engine.Report.Candidate;
import com.example.spellformula.engine.Report.PieceResult;
import com.example.spellformula.format.FormulaDocument.Intent;
import com.example.spellformula.format.FormulaDocument.Kind;
import com.example.spellformula.format.FormulaDocument.Node;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Grades how well a formula does what its {@link Intent} asks. This is a measuring tool, not a Bible
 * rule. Each circuit on the board is graded on its own against the same intent, and each measure is
 * kept separate: there is no single overall score yet.
 *
 * <p>The intended notes are matched to the pieces that sound, choosing the pairing with the least
 * total cents off. Graded measures earn points from 0 to 1, more the closer they come: a note earns
 * 1 / (1 + (cents off / {@code eval.halfPointsCents})²), so it gets half points at that many cents off.
 * Measures the simulator cannot make yet (efficiency, lifetime, battery output) are listed as not
 * modelled, with their targets.
 */
public final class Evaluator {

    private Evaluator() {}

    /** The grades for each circuit (battery) on the board, in the order the batteries appear. */
    public record Evaluation(Intent intent, List<CircuitEvaluation> circuits) {}

    /**
     * @param battery the id of the circuit's battery
     * @param notes one entry per intended note, in the intent's order
     * @param measures every measure, graded or not
     */
    public record CircuitEvaluation(String battery, List<NoteResult> notes, List<Measure> measures) {

        /** The measure with this name. */
        public Measure measure(String name) {
            return measures.stream().filter(m -> m.name().equals(name)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("No measure " + name));
        }
    }

    /**
     * How one intended note came out. piece, sounded, centsOff and loudness are null when no piece
     * was matched to it, and points is then 0.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NoteResult(String intended, Integer piece, String sounded, Double centsOff, Double loudness,
            double points) {}

    public enum Status {
        /** Earns points from 0 to 1. */
        @JsonProperty("graded") GRADED,
        /** Shown for comparison, with no target to grade against. */
        @JsonProperty("reported") REPORTED,
        /** The simulator cannot measure it yet. */
        @JsonProperty("not modelled") NOT_MODELLED
    }

    /** One measure. value, target and points are null where they don't apply. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Measure(String name, Status status, Double value, Double target, Double points, String detail) {}

    /** Measure names, in the order they are listed. */
    public static final String ACCURACY = "accuracy", LOUDNESS = "loudness", BALANCE = "balance", MARGIN = "margin",
            UNWANTED = "unwanted notes", WIDTH = "width", HEIGHT = "height", DEPTH = "depth", LINE_LENGTH = "line length",
            GLYPHS = "glyphs", GLYPH_WEAR = "glyph wear", EFFICIENCY = "efficiency", LIFETIME = "lifetime",
            BATTERY_OUTPUT = "battery output";

    /** Simulates the board and grades it, or returns null when it has no intent. */
    public static Evaluation evaluate(FormulaDocument doc, Physics physics) {
        return doc.intent() == null ? null : evaluate(doc, BoardSimulator.simulate(doc, physics), physics);
    }

    /** Grades a board that has already been simulated, or returns null when it has no intent. */
    public static Evaluation evaluate(FormulaDocument doc, Report report, Physics physics) {
        Intent intent = doc.intent();
        if (intent == null) {
            return null;
        }
        List<Target> targets = intent.notes().stream().map(Target::parse).toList();
        List<CircuitEvaluation> circuits = new ArrayList<>();
        for (FormulaDocument circuit : BoardSimulator.circuits(doc, physics)) {
            circuits.add(circuit(circuit, report, intent, targets, physics));
        }
        return new Evaluation(intent, circuits);
    }

    private static CircuitEvaluation circuit(FormulaDocument circuit, Report report, Intent intent,
            List<Target> targets, Physics physics) {
        String battery = circuit.nodes().stream().filter(n -> n.kind() == Kind.BATTERY).findFirst().orElseThrow().id();
        List<PieceResult> sounding = report.pieces().stream()
                .filter(p -> battery.equals(p.source()) && !p.silent()).toList();
        int[] match = match(sounding, targets);

        double half = physics.get("eval.halfPointsCents");
        double loudTarget = intent.minLoudness() != null ? intent.minLoudness() : physics.get("eval.loudnessTarget");
        List<NoteResult> notes = new ArrayList<>();
        double accuracyPoints = 0, loudPoints = 0, marginPoints = 0, totalCents = 0;
        double faintest = Double.POSITIVE_INFINITY, loudest = 0, worstRunner = 0;
        int matched = 0;
        boolean[] used = new boolean[sounding.size()];
        for (int t = 0; t < targets.size(); t++) {
            if (match[t] < 0) {
                notes.add(new NoteResult(targets.get(t).text(), null, null, null, null, 0));
                continue;
            }
            PieceResult p = sounding.get(match[t]);
            used[match[t]] = true;
            matched++;
            double cents = targets.get(t).centsOff(p.cents());
            double points = 1 / (1 + Math.pow(cents / half, 2));
            double loud = p.loudness();
            double runner = runnerUp(p.candidates());
            notes.add(new NoteResult(targets.get(t).text(), p.index(), p.note(), round(cents), loud, round(points)));
            accuracyPoints += points;
            loudPoints += Math.min(1, loud / loudTarget);
            marginPoints += 1 - runner;
            totalCents += Math.abs(cents);
            faintest = Math.min(faintest, loud);
            loudest = Math.max(loudest, loud);
            worstRunner = Math.max(worstRunner, runner);
        }
        int n = targets.size();
        String sounded = matched + " of " + n + " notes sound";

        List<Measure> measures = new ArrayList<>();
        measures.add(new Measure(ACCURACY, Status.GRADED, matched == 0 ? null : round(totalCents), null,
                round(accuracyPoints / n), sounded + "; value is the total cents off; a note earns half points at "
                + half + " cents off"));
        measures.add(new Measure(LOUDNESS, Status.GRADED, matched == 0 ? null : faintest, loudTarget,
                round(loudPoints / n), "value is the faintest intended note; each note earns loudness / target, up to 1"));
        Double balance = matched == 0 ? null : loudest == 0 ? 0.0 : faintest / loudest;
        measures.add(new Measure(BALANCE, Status.GRADED, balance, null, balance == null ? 0.0 : round(balance),
                "faintest intended note's loudness over the loudest's"));
        measures.add(new Measure(MARGIN, Status.GRADED, matched == 0 ? null : round(worstRunner), null,
                round(marginPoints / n), "value is the closest runner-up's strength over the chosen vibration's,"
                + " worst piece; each note earns 1 minus its ratio"));
        measures.add(unwanted(sounding, used));

        double[] box = box(circuit);
        measures.add(size(WIDTH, box[0], intent.maxWidth()));
        measures.add(size(HEIGHT, box[1], intent.maxHeight()));
        if (box[2] > 0 || intent.maxDepth() != null) {   // listed only off the flat sheet
            measures.add(size(DEPTH, box[2], intent.maxDepth()));
        }
        measures.add(new Measure(LINE_LENGTH, Status.REPORTED, round(lineLength(circuit)), null, null,
                "total length of the circuit's lines"));
        Set<String> ids = circuit.nodes().stream().map(Node::id).collect(Collectors.toSet());
        List<Node> glyphs = circuit.nodes().stream().filter(g -> g.kind() == Kind.GLYPH).toList();
        long tuners = glyphs.stream().filter(g -> g.tuner() != null).count();
        measures.add(new Measure(GLYPHS, Status.REPORTED, round(glyphs.stream().mapToDouble(Node::size).sum()), null,
                null, "value is the total glyph size; " + glyphs.size() + " glyphs, " + tuners + " with a tuner"));
        double wear = report.glyphs().stream().filter(g -> ids.contains(g.node())).mapToDouble(g -> g.wear()).sum();
        measures.add(new Measure(GLYPH_WEAR, Status.REPORTED, round(wear), null, null,
                "sum of each glyph's wear against a plain glyph (1); wear itself is not modelled yet"));
        measures.add(new Measure(EFFICIENCY, Status.NOT_MODELLED, null, intent.minEfficiency(), null,
                "needs the mana-flow and effect rules"));
        measures.add(new Measure(LIFETIME, Status.NOT_MODELLED, null, intent.minLifetimeHours(), null,
                "hours of use before breaking; needs wear (Law 4)"));
        measures.add(new Measure(BATTERY_OUTPUT, Status.NOT_MODELLED, null, intent.maxBatteryOutput(), null,
                "mana per second drawn from the battery; needs mana flow"));
        return new CircuitEvaluation(battery, notes, measures);
    }

    /** Pieces that sound but match no intended note, weighed by how loud they are. */
    private static Measure unwanted(List<PieceResult> sounding, boolean[] used) {
        double total = 0, extra = 0;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < sounding.size(); i++) {
            double loud = sounding.get(i).loudness();
            total += loud;
            if (!used[i]) {
                extra += loud;
                names.add("piece " + sounding.get(i).index() + " sounds " + sounding.get(i).note()
                        + " at loudness " + round(loud));
            }
        }
        String detail = names.isEmpty() ? "none" : String.join("; ", names);
        return new Measure(UNWANTED, Status.GRADED, (double) names.size(), null,
                round(total == 0 ? 1 : 1 - extra / total), detail + "; points are the share of loudness in intended notes");
    }

    private static Measure size(String name, double value, Double max) {
        if (max == null) {
            return new Measure(name, Status.REPORTED, round(value), null, null, "board units; no target set");
        }
        return new Measure(name, Status.GRADED, round(value), max, round(value <= max ? 1 : max / value),
                "board units; points are target / value, up to 1");
    }

    private static double runnerUp(List<Candidate> candidates) {
        if (candidates.size() < 2 || candidates.get(0).strength() <= 0) {
            return 0;
        }
        return candidates.get(1).strength() / candidates.get(0).strength();
    }

    /** The circuit's bounding box {width, height, depth}, including where its lines curve out. */
    private static double[] box(FormulaDocument doc) {
        double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        List<double[]> points = new ArrayList<>(doc.nodes().stream().map(n -> Surfaces.xyz(n.position())).toList());
        forEachLine(doc, (curve, a, b) -> points.addAll(List.of(Curve.polyline(curve, a, b))));
        for (double[] p : points) {
            for (int k = 0; k < 3; k++) {
                min[k] = Math.min(min[k], p[k]);
                max[k] = Math.max(max[k], p[k]);
            }
        }
        return points.isEmpty() ? new double[3] : new double[] {max[0] - min[0], max[1] - min[1], max[2] - min[2]};
    }

    private static double lineLength(FormulaDocument doc) {
        double[] total = {0};
        forEachLine(doc, (curve, a, b) -> total[0] += curve == null ? Geometry.distance(a, b) : curve.length(a, b));
        return total[0];
    }

    private interface LineVisitor {
        void visit(Curve curve, double[] a, double[] b);
    }

    private static void forEachLine(FormulaDocument doc, LineVisitor visitor) {
        Map<String, Node> byId = new HashMap<>();
        doc.nodes().forEach(n -> byId.put(n.id(), n));
        Curve[] curves = Surfaces.curves(doc);
        for (int i = 0; i < curves.length; i++) {
            FormulaDocument.Line l = doc.lines().get(i);
            visitor.visit(curves[i], Surfaces.xyz(byId.get(l.from()).position()), Surfaces.xyz(byId.get(l.to()).position()));
        }
    }

    /**
     * For each target, the index of the sounding piece matched to it, or -1. Picks the pairing with
     * the least total cents off, where a missing note costs an octave (as does any match worse than one).
     */
    static int[] match(List<PieceResult> pieces, List<Target> targets) {
        int n = targets.size(), full = 1 << n, p = pieces.size();
        double[][] cost = new double[p + 1][full];
        int[][] pick = new int[p + 1][full];
        for (double[] row : cost) {
            Arrays.fill(row, Double.POSITIVE_INFINITY);
        }
        cost[0][0] = 0;
        for (int i = 0; i < p; i++) {
            for (int mask = 0; mask < full; mask++) {
                if (cost[i][mask] == Double.POSITIVE_INFINITY) {
                    continue;
                }
                if (cost[i][mask] < cost[i + 1][mask]) {
                    cost[i + 1][mask] = cost[i][mask];
                    pick[i + 1][mask] = -1;
                }
                for (int t = 0; t < n; t++) {
                    if ((mask & 1 << t) != 0) {
                        continue;
                    }
                    double c = cost[i][mask] + Math.min(Note.OCTAVE, Math.abs(targets.get(t).centsOff(pieces.get(i).cents())));
                    // Ties go to matching, so a note an octave off still counts as sounded.
                    if (c <= cost[i + 1][mask | 1 << t]) {
                        cost[i + 1][mask | 1 << t] = c;
                        pick[i + 1][mask | 1 << t] = t;
                    }
                }
            }
        }
        int best = 0;
        double bestCost = Double.POSITIVE_INFINITY;
        for (int mask = 0; mask < full; mask++) {
            double c = cost[p][mask] + Note.OCTAVE * (n - Integer.bitCount(mask));
            if (c < bestCost || c == bestCost && Integer.bitCount(mask) > Integer.bitCount(best)) {
                bestCost = c;
                best = mask;
            }
        }
        int[] match = new int[n];
        Arrays.fill(match, -1);
        for (int i = p, mask = best; i > 0; i--) {
            int t = pick[i][mask];
            if (t >= 0) {
                match[t] = i - 1;
                mask &= ~(1 << t);
            }
        }
        return match;
    }

    /** An intended note: a pitch class, and an octave unless any octave will do. */
    record Target(String text, Note note, Integer octave) {

        private static final Pattern NAME = Pattern.compile("^([A-G])(#|♯|b|♭)?([0-8])?$");
        private static final String LETTERS = "C D EF G A B";

        static Target parse(String text) {
            Matcher m = NAME.matcher(text);
            if (!m.matches()) {
                throw new FormulaFormatException("Not a note: " + text);
            }
            int semitone = LETTERS.indexOf(m.group(1));
            if (m.group(2) != null) {
                semitone += m.group(2).equals("#") || m.group(2).equals("♯") ? 1 : -1;
            }
            Integer octave = m.group(3) == null ? null : Integer.parseInt(m.group(3)) + Math.floorDiv(semitone, 12);
            return new Target(text, Note.values()[Math.floorMod(semitone, 12)], octave);
        }

        /** The pitch minus this note: its own octave if it has one, else the nearest. */
        double centsOff(double pitchCents) {
            double aim = octave == null ? note.nearestOctave(pitchCents) : note.cents() + Note.OCTAVE * (octave - 4);
            return pitchCents - aim;
        }
    }

    private static double round(double v) {
        return Math.round(v * 1e4) / 1e4;
    }
}
