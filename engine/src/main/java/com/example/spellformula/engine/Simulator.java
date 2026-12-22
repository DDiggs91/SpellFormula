package com.example.spellformula.engine;

import com.example.spellformula.engine.Formula.Line;
import com.example.spellformula.engine.Formula.Node;
import com.example.spellformula.engine.Report.Candidate;
import com.example.spellformula.engine.Report.GlyphResult;
import com.example.spellformula.engine.Report.LineResult;
import com.example.spellformula.engine.Report.PieceResult;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Works out how a formula vibrates, under the provisional rules in docs/provisional-physics.md.
 *
 * <p>The whole sheet is one set of equations. Every line is sampled at {@code sample.spacing}; the
 * wave between two sample points is solved exactly, so the spacing only matters for where the hum's
 * link across gaps is felt. Runs of samples that no link touches are merged back into longer exact
 * pieces, which gives the same answer with a smaller system.
 *
 * <p>A frequency is a vibration (mode) of the formula when the system has a solution there. The
 * number of negative pivots of the system changes by one at each mode, so one scan over frequency
 * plus bisection finds every mode in range, with no back-and-forth.
 */
public final class Simulator {

    /** Longest piece a run of unlinked samples is merged into, kept short so k × length stays below pi. */
    private static final double MERGE = 1.0;
    private static final double BISECT = 1e-11;
    /** A share of energy below this is rounding noise (a piece no link reaches), not a vibration. */
    private static final double NOISE = 1e-12;

    /** Slack on distances along lines, so points exactly at the reach count the same wherever the formula sits. */
    private static final double ROUNDING = 1e-9;

    private Simulator() {}

    public static Report simulate(Formula formula, Physics p) {
        return simulate(formula, p, 0);
    }

    /** The same, numbering the pieces from firstPiece, for a formula that is one circuit of a larger board. */
    public static Report simulate(Formula formula, Physics p, int firstPiece) {
        return simulate(formula, p, firstPiece, new SolveLog());
    }

    /** The same, noting in the log what it cost and which vibrations it found. */
    public static Report simulate(Formula formula, Physics p, int firstPiece, SolveLog log) {
        log.start(SolveLog.Stage.SETUP);
        try {
            return new Model(formula, p, log).solve(firstPiece);
        } finally {
            log.stop();
        }
    }

    // ------------------------------------------------------------------ the model

    private static final class Model {
        final Formula f;
        final SolveLog log;
        final double speed, strength, linkStrength, reach, fade, touch, spacing, undriven, leak, tunerWear;
        final int steps, candidates;
        final double kLo, kHi;

        // Fine sample points. Point 0 is the battery.
        final List<double[]> pos = new ArrayList<>();
        final List<Integer> pointPiece = new ArrayList<>();
        final int[] nodePoint;             // node index -> point, or -1 when the node is on no line
        final int[] nodePiece;             // node index -> piece
        final int[][] linePoints;          // line index -> its sample points, start to end
        final double[] lineStep;           // line index -> spacing of its samples
        int pieces;
        boolean[] reached;                 // piece -> the hum reaches it from the battery's piece, directly or through others
        double[][] link;                   // between fine points (dense, mostly zero)
        double[] linkRowSum;

        // The reduced system: kept points (minus the battery) and merged elements.
        int[] keptIndex;                   // fine point -> row in the system, or -1 (battery / merged away)
        int size;
        final List<Element> elements = new ArrayList<>();
        final List<int[]> linkPairs = new ArrayList<>();   // {row i, row j} with i < j, nonzero link
        double[] linkDiag;                 // per row: the link's pull back to its own place
        final List<double[]> glyphRows = new ArrayList<>(); // {row, note cents, size, node, tuner octave or NaN}

        int firstPoint = -1;               // the sample next to the battery on its line
        double firstStep;

        /** A merged piece of line between two kept points: rows a, b (-1 = battery), its length. */
        record Element(int a, int b, double h, int line, int fineFrom, int fineTo) {}

        Model(Formula formula, Physics p, SolveLog log) {
            this.f = formula;
            this.log = log;
            speed = p.get("wave.speed");
            strength = p.get("glyph.strength");
            linkStrength = p.get("link.strength");
            reach = p.get("link.reach");
            fade = p.get("link.fade");
            touch = p.get("link.touch");
            spacing = p.get("sample.spacing");
            undriven = p.get("drive.undriven");
            leak = p.get("hum.leak");
            tunerWear = p.get("tuner.wear");
            steps = Math.max(10, (int) Math.round(p.get("search.steps")));
            candidates = Math.max(1, (int) Math.round(p.get("report.candidates")));
            double low = p.get("search.lowCents"), high = p.get("search.highCents");
            if (!(low < high)) {
                throw new IllegalArgumentException("search.lowCents must be below search.highCents");
            }
            kLo = Math.PI * Note.hz(low) / (2 * speed);
            kHi = Math.PI * Note.hz(high) / (2 * speed);
            nodePoint = new int[f.nodes().size()];
            nodePiece = new int[f.nodes().size()];
            linePoints = new int[f.lines().size()][];
            lineStep = new double[f.lines().size()];
            check();
            sample();
            findLinks();
            findReached();
            reduce();
            log.circuit(size);
        }

        /** A node's id, or the battery's for {@link Formula#BATTERY}; "?" for an index that does not exist. */
        String idOf(int node) {
            if (node == Formula.BATTERY) {
                return f.battery().id();
            }
            return node >= 0 && node < f.nodes().size() ? f.nodes().get(node).id() : "?";
        }

        /** A line's ends, for messages: "n1–n2". */
        String ends(int line) {
            Line l = f.lines().get(line);
            return idOf(l.from()) + "–" + idOf(l.to());
        }

        double[] at(int node) {
            if (node == Formula.BATTERY) {
                return new double[] {f.battery().x(), f.battery().y(), f.battery().z()};
            }
            Node n = f.nodes().get(node);
            return new double[] {n.x(), n.y(), n.z()};
        }

        /** A line's length: straight, or along the surface it follows. */
        double lineLength(int line) {
            Line l = f.lines().get(line);
            double[] a = at(l.from()), b = at(l.to());
            return l.curve() == null ? Geometry.distance(a, b) : l.curve().length(a, b);
        }

        /** True when two lines meet somewhere other than a shared node. */
        boolean crosses(int i, int j) {
            Line p = f.lines().get(i), q = f.lines().get(j);
            double[] pa = at(p.from()), pb = at(p.to()), qa = at(q.from()), qb = at(q.to());
            if (p.curve() == null && q.curve() == null) {
                return Geometry.segmentDistance(pa, pb, qa, qb) < 1e-9;
            }
            double slack = Curve.crossingSlack(p.curve(), pa, pb) + Curve.crossingSlack(q.curve(), qa, qb);
            return Curve.distance(Curve.polyline(p.curve(), pa, pb), Curve.polyline(q.curve(), qa, qb)) < slack + 1e-9;
        }

        // ---------- checks

        void check() {
            int n = f.nodes().size();
            int[] degree = new int[n];
            int batteryDegree = 0;
            for (int i = 0; i < f.lines().size(); i++) {
                Line l = f.lines().get(i);
                for (int end : new int[] {l.from(), l.to()}) {
                    if (end < Formula.BATTERY || end >= n) {
                        throw new IllegalArgumentException("Line " + ends(i) + " refers to a node that does not exist");
                    }
                    if (end == Formula.BATTERY) {
                        batteryDegree++;
                    } else {
                        degree[end]++;
                    }
                }
                if (l.from() == l.to()) {
                    throw new IllegalArgumentException("Line " + ends(i) + " starts and ends at the same point");
                }
                if (lineLength(i) < 1e-9) {
                    throw new IllegalArgumentException("Line " + ends(i) + " has no length");
                }
                for (int j = 0; j < i; j++) {
                    Line m = f.lines().get(j);
                    if (Math.min(l.from(), l.to()) == Math.min(m.from(), m.to())
                            && Math.max(l.from(), l.to()) == Math.max(m.from(), m.to())) {
                        throw new IllegalArgumentException("Lines " + ends(j) + " and " + ends(i) + " join the same points");
                    }
                }
            }
            if (batteryDegree > 1) {
                throw new IllegalArgumentException("The battery can feed only one line; split it with a junction");
            }
            for (int i = 0; i < n; i++) {
                Node node = f.nodes().get(i);
                if (node.kind() == null) {
                    throw new IllegalArgumentException("Node " + f.nodes().get(i).id() + " has no kind");
                }
                if (node.isGlyph() && node.type() == null) {
                    throw new IllegalArgumentException("Glyph " + f.nodes().get(i).id() + " has no type");
                }
                if (node.isGlyph() && !(node.size() > 0)) {
                    throw new IllegalArgumentException("Glyph " + f.nodes().get(i).id() + " needs a size above 0");
                }
                if (degree[i] > 4) {
                    throw new IllegalArgumentException(
                            "Node " + f.nodes().get(i).id() + " has " + degree[i] + " lines: a split has at most 3 branches (X)");
                }
                if (node.kind() == Formula.Kind.OUTPUT && degree[i] != 1) {
                    throw new IllegalArgumentException("Output " + f.nodes().get(i).id() + " must be at the end of exactly one line");
                }
            }
            // Lines may meet only at a shared node.
            for (int i = 0; i < f.lines().size(); i++) {
                for (int j = 0; j < i; j++) {
                    Line a = f.lines().get(i), b = f.lines().get(j);
                    if (a.from() == b.from() || a.from() == b.to() || a.to() == b.from() || a.to() == b.to()) {
                        continue;
                    }
                    if (crosses(i, j)) {
                        throw new IllegalArgumentException("Lines " + ends(j) + " and " + ends(i)
                                + " cross: lines may meet only at a junction");
                    }
                }
            }
        }

        // ---------- sampling and pieces

        void sample() {
            int n = f.nodes().size();
            // Pieces: connected sets of lines. The battery's piece is 0.
            int[] parent = new int[n + 1];   // index n is the battery
            for (int i = 0; i <= n; i++) {
                parent[i] = i;
            }
            boolean[] onLine = new boolean[n];
            for (Line l : f.lines()) {
                int a = l.from() == Formula.BATTERY ? n : l.from(), b = l.to() == Formula.BATTERY ? n : l.to();
                parent[root(parent, a)] = root(parent, b);
                if (a < n) onLine[a] = true;
                if (b < n) onLine[b] = true;
            }
            int[] pieceOfRoot = new int[n + 1];
            Arrays.fill(pieceOfRoot, -1);
            pieceOfRoot[root(parent, n)] = 0;
            pieces = 1;
            for (int i = 0; i < n; i++) {
                int r = root(parent, i);
                if (pieceOfRoot[r] < 0) {
                    pieceOfRoot[r] = pieces++;
                }
                nodePiece[i] = pieceOfRoot[r];
            }
            // A separate path has no battery, so only its glyphs can give it a pitch.
            for (int c = 1; c < pieces; c++) {
                boolean hasGlyph = false;
                String someNode = null;
                for (int i = 0; i < n; i++) {
                    if (nodePiece[i] != c || !onLine[i]) continue;
                    hasGlyph |= f.nodes().get(i).isGlyph();
                    if (someNode == null) someNode = f.nodes().get(i).id();
                }
                if (someNode != null && !hasGlyph) {
                    throw new IllegalArgumentException("The separate path through " + someNode
                            + " has no glyph: a path with no battery needs at least one glyph");
                }
            }

            point(at(Formula.BATTERY), 0);
            for (int i = 0; i < n; i++) {
                nodePoint[i] = onLine[i] ? point(at(i), nodePiece[i]) : -1;
            }
            for (int li = 0; li < f.lines().size(); li++) {
                Line l = f.lines().get(li);
                int from = l.from() == Formula.BATTERY ? 0 : nodePoint[l.from()];
                int to = l.to() == Formula.BATTERY ? 0 : nodePoint[l.to()];
                double[] a = pos.get(from), b = pos.get(to);
                double length = lineLength(li);
                int m = Math.max(1, (int) Math.rint(length / spacing));
                int piece = pointPiece.get(from);
                int[] pts = new int[m + 1];
                pts[0] = from;
                pts[m] = to;
                for (int s = 1; s < m; s++) {
                    double t = (double) s / m;
                    pts[s] = point(l.curve() == null ? Geometry.lerp(a, b, t) : l.curve().at(a, b, t), piece);
                }
                linePoints[li] = pts;
                lineStep[li] = length / m;
                if (l.from() == Formula.BATTERY) {
                    firstPoint = pts[1];
                    firstStep = lineStep[li];
                } else if (l.to() == Formula.BATTERY) {
                    firstPoint = pts[m - 1];
                    firstStep = lineStep[li];
                }
            }
        }

        static int root(int[] parent, int i) {
            while (parent[i] != i) {
                parent[i] = parent[parent[i]];
                i = parent[i];
            }
            return i;
        }

        int point(double[] xy, int piece) {
            pos.add(xy);
            pointPiece.add(piece);
            return pos.size() - 1;
        }

        // ---------- the hum's link across gaps

        void findLinks() {
            int n = pos.size();
            List<List<double[]>> next = new ArrayList<>();   // {neighbour, length}
            for (int i = 0; i < n; i++) {
                next.add(new ArrayList<>());
            }
            double[] weight = new double[n];
            for (int li = 0; li < linePoints.length; li++) {
                int[] pts = linePoints[li];
                for (int s = 0; s + 1 < pts.length; s++) {
                    next.get(pts[s]).add(new double[] {pts[s + 1], lineStep[li]});
                    next.get(pts[s + 1]).add(new double[] {pts[s], lineStep[li]});
                    weight[pts[s]] += lineStep[li] / 2;
                    weight[pts[s + 1]] += lineStep[li] / 2;
                }
            }
            link = new double[n][n];
            linkRowSum = new double[n];
            double atReach = 1 / Math.pow(reach, fade);
            double[] along = new double[n];
            for (int i = 0; i < n; i++) {
                // Distance along the lines from i (shortest path), only as far as the reach.
                Arrays.fill(along, Double.POSITIVE_INFINITY);
                along[i] = 0;
                PriorityQueue<double[]> queue = new PriorityQueue<>(Comparator.comparingDouble(e -> e[1]));
                queue.add(new double[] {i, 0});
                while (!queue.isEmpty()) {
                    double[] e = queue.poll();
                    int a = (int) e[0];
                    if (e[1] > along[a] || e[1] >= reach) {
                        continue;
                    }
                    for (double[] edge : next.get(a)) {
                        int b = (int) edge[0];
                        double d = e[1] + edge[1];
                        if (d < along[b]) {
                            along[b] = d;
                            queue.add(new double[] {b, d});
                        }
                    }
                }
                double[] pi = pos.get(i);
                for (int j = 0; j < n; j++) {
                    if (j == i || along[j] < reach - ROUNDING) {
                        continue;
                    }
                    double gap = Geometry.distance(pi, pos.get(j));
                    if (gap >= reach) {
                        continue;
                    }
                    if (gap < touch) {
                        throw new IllegalArgumentException(String.format(
                                "Lines touch near %s and %s: join them with a junction or move them apart",
                                Geometry.format(pi), Geometry.format(pos.get(j))));
                    }
                    link[i][j] = linkStrength * (1 / Math.pow(Math.max(gap, touch), fade) - atReach) * weight[i] * weight[j];
                    linkRowSum[i] += link[i][j];
                }
            }
        }

        /** Which pieces the hum reaches from the battery's piece, through links between pieces. */
        void findReached() {
            boolean[][] touches = new boolean[pieces][pieces];
            for (int i = 0; i < link.length; i++) {
                for (int j = 0; j < link.length; j++) {
                    if (link[i][j] != 0) touches[pointPiece.get(i)][pointPiece.get(j)] = true;
                }
            }
            reached = new boolean[pieces];
            reached[0] = true;
            java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>(List.of(0));
            while (!queue.isEmpty()) {
                int c = queue.poll();
                for (int d = 0; d < pieces; d++) {
                    if (touches[c][d] && !reached[d]) {
                        reached[d] = true;
                        queue.add(d);
                    }
                }
            }
        }

        // ---------- reducing to kept points and merged elements

        void reduce() {
            int n = pos.size();
            boolean[] keep = new boolean[n];
            keep[0] = true;
            for (int p : nodePoint) {
                if (p >= 0) keep[p] = true;
            }
            for (int i = 0; i < n; i++) {
                if (linkRowSum[i] != 0) keep[i] = true;
                for (int j = 0; j < n && !keep[i]; j++) {
                    if (link[j][i] != 0) keep[i] = true;
                }
            }
            if (firstPoint >= 0) keep[firstPoint] = true;
            keptIndex = new int[n];
            Arrays.fill(keptIndex, -1);
            size = 0;
            for (int i = 1; i < n; i++) {
                if (keep[i]) keptIndex[i] = size++;
            }
            for (int li = 0; li < linePoints.length; li++) {
                int[] pts = linePoints[li];
                int start = 0;
                for (int s = 1; s < pts.length; s++) {
                    boolean end = s == pts.length - 1 || keep[pts[s]] || (s - start + 1) * lineStep[li] > MERGE + 1e-9;
                    if (end) {
                        keep[pts[s]] = true;
                        if (keptIndex[pts[s]] < 0 && pts[s] != 0) keptIndex[pts[s]] = size++;
                        elements.add(new Element(keptIndex[pts[start]], keptIndex[pts[s]], (s - start) * lineStep[li], li, start, s));
                        start = s;
                    }
                }
            }
            linkDiag = new double[size];
            for (int i = 0; i < n; i++) {
                int ri = keptIndex[i];
                if (ri < 0) continue;
                linkDiag[ri] = linkRowSum[i];
                for (int j = i + 1; j < n; j++) {
                    if (link[i][j] != 0 && keptIndex[j] >= 0) {
                        linkPairs.add(new int[] {ri, keptIndex[j], i, j});
                    }
                }
            }
            for (int i = 0; i < f.nodes().size(); i++) {
                Node node = f.nodes().get(i);
                if (node.isGlyph() && nodePoint[i] >= 0) {
                    glyphRows.add(new double[] {keptIndex[nodePoint[i]], node.type().note().cents(), node.size(), i,
                            node.tunerOctave() == null ? Double.NaN : node.tunerOctave()});
                }
            }
        }

        // ---------- the equations

        double detune(double noteCents, double k) {
            double c = cents(k) - noteCents;
            return c / 1200 - Math.rint(c / 1200);
        }

        /**
         * A glyph's detune at wavenumber k, as a fraction of an octave (-1/2 to 1/2): from the nearest octave of
         * its note, or for a glyph in an octave tuner, from its note in the tuner's octave. A tuned glyph has no
         * detune (NaN) outside that octave: there it neither draws nor holds.
         */
        double glyphDetune(double[] g, double k) {
            if (Double.isNaN(g[4])) return detune(g[1], k);
            double d = (cents(k) - g[1] - 1200 * (g[4] - 4)) / 1200;
            return Math.abs(d) <= 0.5 ? d : Double.NaN;
        }

        /** The glyph's draw toward its note, as the sin term of the balance (0 outside a tuner's octave). */
        double glyphDraw(double[] g, double k) {
            double d = glyphDetune(g, k);
            return Double.isNaN(d) ? 0 : Math.sin(2 * Math.PI * d);
        }

        /** How close the pitch is to the glyph's note, 1 on it, 0 at a tritone or outside a tuner's octave. */
        double glyphCloseness(double[] g, double k) {
            double d = glyphDetune(g, k);
            return Double.isNaN(d) ? 0 : (1 + Math.cos(2 * Math.PI * d)) / 2;
        }

        double cents(double k) {
            return 1200 * Math.log(2 * speed * k / Math.PI / Note.A4_HZ) / Math.log(2);
        }

        /** Sum of outward slopes at every kept point, plus the glyph and link terms, battery removed. */
        double[][] matrix(double k, int scaledLine, double lineScale) {
            double[][] a = new double[size][size];
            for (Element e : elements) {
                double h = e.line == scaledLine ? e.h * lineScale : e.h;
                double c = Math.cos(k * h), s = Math.sin(k * h);
                if (e.a >= 0) a[e.a][e.a] -= k * c / s;
                if (e.b >= 0) a[e.b][e.b] -= k * c / s;
                if (e.a >= 0 && e.b >= 0) {
                    a[e.a][e.b] += k / s;
                    a[e.b][e.a] += k / s;
                }
            }
            for (double[] g : glyphRows) {
                a[(int) g[0]][(int) g[0]] += strength * g[2] * k * k * glyphDraw(g, k);
            }
            for (int[] pr : linkPairs) {
                a[pr[0]][pr[1]] += link[pr[2]][pr[3]];
                a[pr[1]][pr[0]] += link[pr[2]][pr[3]];
            }
            for (int i = 0; i < size; i++) {
                a[i][i] -= linkDiag[i];
            }
            return a;
        }

        /** Negative pivots of the system, adjusted for merged elements (Wittrick-Williams). */
        int count(double k) {
            log.solved();
            int negatives = negativePivots(matrix(k, -1, 1));
            for (Element e : elements) {
                negatives -= (int) Math.floor(k * e.h / Math.PI);
            }
            return negatives;
        }

        /** Every mode in range, as {k, how many share it}, low to high. */
        List<double[]> modes() {
            List<double[]> found = new ArrayList<>();
            double[] ks = new double[steps + 1];
            int[] counts = new int[steps + 1];
            for (int i = 0; i <= steps; i++) {
                ks[i] = i == steps ? kHi : kLo * Math.pow(kHi / kLo, (double) i / steps);
            }
            log.start(SolveLog.Stage.SCAN);
            // Every frequency is independent, so the scan and the bisections run in parallel.
            java.util.stream.IntStream.rangeClosed(0, steps).parallel().forEach(i -> counts[i] = count(ks[i]));
            log.start(SolveLog.Stage.REFINE);
            List<List<double[]>> perStep = java.util.stream.IntStream.range(0, steps).parallel().mapToObj(i -> {
                List<double[]> here = new ArrayList<>();
                split(ks[i], counts[i], ks[i + 1], counts[i + 1], here);
                return here;
            }).toList();
            perStep.forEach(found::addAll);
            found.forEach(m -> log.mode(2 * speed * m[0] / Math.PI, (int) m[1]));
            return found;
        }

        void split(double a, int ca, double b, int cb, List<double[]> found) {
            if (ca == cb) {
                return;
            }
            if (b - a < BISECT) {
                found.add(new double[] {b, Math.abs(cb - ca)});
                return;
            }
            double m = (a + b) / 2;
            int cm = count(m);
            split(a, ca, m, cm, found);
            split(m, cm, b, cb, found);
        }

        /** The shapes of a mode: the system's near-null vectors at k, by inverse iteration. */
        double[][] shapes(double k, int howMany) {
            double[][] a = matrix(k, -1, 1);
            double[][] x = new double[howMany][size];
            for (int v = 0; v < howMany; v++) {
                for (int r = 0; r < size; r++) {
                    x[v][r] = 1 + 0.5 * Math.sin(1.618 * (r + 1) * (v + 1)) + 0.25 * Math.cos(0.7 * r * (v + 2));
                }
            }
            log.solved();
            Lu lu = new Lu(a);
            for (int iteration = 0; iteration < 3; iteration++) {
                for (int v = 0; v < howMany; v++) {
                    x[v] = lu.solve(x[v]);
                }
                orthonormalise(x);
            }
            return x;
        }

        /** Heights at every fine point, from the heights at the kept points. */
        double[] fine(double k, double[] kept) {
            double[] u = new double[pos.size()];
            for (int i = 1; i < pos.size(); i++) {
                if (keptIndex[i] >= 0) u[i] = kept[keptIndex[i]];
            }
            for (Element e : elements) {
                int[] pts = linePoints[e.line];
                double ua = e.a >= 0 ? kept[e.a] : 0, ub = e.b >= 0 ? kept[e.b] : 0;
                double s = Math.sin(k * e.h);
                double step = e.h / (e.fineTo - e.fineFrom);
                for (int q = e.fineFrom + 1; q < e.fineTo; q++) {
                    double x = (q - e.fineFrom) * step;
                    u[pts[q]] = Math.abs(s) < 1e-12 ? 0 : (ua * Math.sin(k * (e.h - x)) + ub * Math.sin(k * x)) / s;
                }
            }
            return u;
        }

        // ---------- choosing what each piece sounds

        record Shape(double k, double[] kept, double[] u, double[] energy, double total, double drive) {}

        record Option(Shape shape, double cents, double strength, double share, double hold, double drive) {}

        Report solve(int firstPiece) {
            List<String> notes = new ArrayList<>();
            List<Shape> shapes = new ArrayList<>();
            if (size > 0 && firstPoint >= 0) {
                List<double[]> modes = modes();
                log.start(SolveLog.Stage.SHAPES);
                // Each mode's shape is independent too; the list keeps their order.
                List<double[][]> bases = modes.parallelStream().map(m -> shapes(m[0], (int) m[1])).toList();
                log.start(SolveLog.Stage.CHOOSE);
                for (int m = 0; m < modes.size(); m++) {
                    double k = modes.get(m)[0];
                    double[][] basis = bases.get(m);
                    if (basis.length > 1) {
                        basis = favourDrive(k, basis);
                    }
                    for (double[] kept : basis) {
                        double[] u = fine(k, kept);
                        double total = 0;
                        for (int li = 0; li < linePoints.length; li++) {
                            int[] pts = linePoints[li];
                            for (int s = 0; s + 1 < pts.length; s++) {
                                total += lineStep[li] * (sq(u[pts[s]]) + sq(u[pts[s + 1]])) / 2;
                            }
                        }
                        if (!(total > 0)) continue;
                        double slope = k * u[firstPoint] / Math.sin(k * firstStep);
                        u = withoutBounce(u);
                        double[] energy = new double[pieces];
                        for (int li = 0; li < linePoints.length; li++) {
                            int[] pts = linePoints[li];
                            for (int s = 0; s + 1 < pts.length; s++) {
                                energy[pointPiece.get(pts[s])] += lineStep[li] * (sq(u[pts[s]]) + sq(u[pts[s + 1]])) / 2;
                            }
                        }
                        shapes.add(new Shape(k, kept, u, energy, total, slope * slope / (k * k * total)));
                    }
                }
            }
            double topDrive = shapes.stream().mapToDouble(Shape::drive).max().orElse(0);
            List<List<Option>> options = new ArrayList<>();
            for (int c = 0; c < pieces; c++) {
                options.add(new ArrayList<>());
            }
            for (Shape sh : shapes) {
                if (sh.drive <= undriven * topDrive) continue;
                for (int c = 0; c < pieces; c++) {
                    if (!reached[c]) continue;   // the battery cannot drive it, whatever rounding says
                    double peak = peak(sh.u, c);
                    if (peak == 0) continue;
                    double hold = 0;
                    boolean anyGlyph = false;
                    for (double[] g : glyphRows) {
                        int node = (int) g[3];
                        if (nodePiece[node] != c) continue;
                        anyGlyph = true;
                        double influence = sq(sh.u[nodePoint[node]] / peak);
                        hold += g[2] * influence * glyphCloseness(g, sh.k);
                    }
                    if (!anyGlyph) hold = 1.0;   // only the battery's piece may have no glyph
                    double share = sh.energy[c] / sh.total;
                    if (share < NOISE) continue;
                    double score = share * hold;
                    if (score > 0) {
                        options.get(c).add(new Option(sh, cents(sh.k), score, share, hold, sh.drive / topDrive));
                    }
                }
            }
            for (List<Option> o : options) {
                o.sort(Comparator.comparingDouble(op -> -op.strength));   // stable: ties keep the lower pitch
            }

            // ----- pieces
            List<PieceResult> pieceResults = new ArrayList<>();
            for (int c = 0; c < pieces; c++) {
                final int piece = c;
                int glyphCount = 0, outputCount = 0;
                for (int i = 0; i < f.nodes().size(); i++) {
                    if (nodePiece[i] != c) continue;
                    if (f.nodes().get(i).isGlyph()) glyphCount++;
                    if (f.nodes().get(i).kind() == Formula.Kind.OUTPUT) outputCount++;
                }
                List<Candidate> list = options.get(c).stream().limit(candidates).map(o -> new Candidate(
                        Note.hz(o.cents), o.cents, Note.name(o.cents), o.cents - Note.nearest(o.cents).nearestOctave(o.cents),
                        o.strength, o.share, o.hold, o.drive, o.share * o.drive / (o.drive + leak))).toList();
                if (list.isEmpty()) {
                    pieceResults.add(new PieceResult(firstPiece + c, f.battery().id(), c == 0, true, null, null, null, null, null, null, null,
                            glyphCount, outputCount, list));
                    boolean onLine = c == 0 ? firstPoint >= 0
                            : java.util.stream.IntStream.range(0, f.nodes().size()).anyMatch(i -> nodePiece[i] == piece && nodePoint[i] >= 0);
                    notes.add(c == 0
                            ? (onLine ? "The battery's piece is silent: no vibration in range." : "The battery feeds no line, so nothing vibrates.")
                            : "Separate path " + (firstPiece + c) + (onLine ? " is silent: no vibration the battery drives reaches it."
                                    : " is not on any line, so it cannot vibrate."));
                } else {
                    Candidate best = list.getFirst();
                    pieceResults.add(new PieceResult(firstPiece + c, f.battery().id(), c == 0, false, best.hz(), best.cents(), best.note(), best.centsOff(),
                            best.loudness(), best.share(), best.strength(), glyphCount, outputCount, list));
                    if (list.size() > 1 && list.get(1).strength() > 0.9 * best.strength()) {
                        notes.add((c == 0 ? "The battery's piece" : "Separate path " + (firstPiece + c)) + " is a close call: "
                                + String.format("%.1f Hz has strength %.3f against %.3f for %.1f Hz", list.get(1).hz(),
                                        list.get(1).strength(), best.strength(), best.hz())
                                + ", so a small change could flip it.");
                    }
                }
            }

            // ----- push: first-order shift of each piece's chosen mode
            double[] pushGlyph = new double[f.nodes().size()];
            Double[] glyphPush = new Double[f.nodes().size()];
            Double[] linePush = new Double[f.lines().size()];
            Double[] influence = new Double[f.nodes().size()];
            Double[] detune = new Double[f.nodes().size()];
            List<List<Double>> waves = new ArrayList<>();
            for (int li = 0; li < f.lines().size(); li++) {
                waves.add(List.of());
            }
            for (int c = 0; c < pieces; c++) {
                if (options.get(c).isEmpty()) continue;
                Shape sh = options.get(c).getFirst().shape;
                double k = sh.k;
                double[] u = sh.kept;
                double dk = 1e-6 * k;
                double slopeK = (quad(matrix(k + dk, -1, 1), u) - quad(matrix(k - dk, -1, 1), u)) / (2 * dk);
                double peak = peak(sh.u, c);
                int sign = 1;
                double biggest = 0;
                for (int i = 0; i < pos.size(); i++) {
                    if (pointPiece.get(i) == c && Math.abs(sh.u[i]) > biggest) {
                        biggest = Math.abs(sh.u[i]);
                        sign = sh.u[i] >= 0 ? 1 : -1;
                    }
                }
                for (double[] g : glyphRows) {
                    int node = (int) g[3];
                    if (nodePiece[node] != c) continue;
                    int row = (int) g[0];
                    double dA = strength * g[2] * k * k * glyphDraw(g, k) * u[row] * u[row];
                    glyphPush[node] = pushCents(-dA / slopeK, k);
                    influence[node] = sq(sh.u[nodePoint[node]] / peak);
                    detune[node] = Double.isNaN(g[4]) ? detune(g[1], k) * 1200 : cents(k) - g[1] - 1200 * (g[4] - 4);
                }
                for (int li = 0; li < f.lines().size(); li++) {
                    int[] pts = linePoints[li];
                    if (pointPiece.get(pts[0]) != c) continue;
                    double eps = 1e-4;
                    double dA = (quad(matrix(k, li, 1 + eps), u) - quad(matrix(k, li, 1 - eps), u))
                            / (Math.log(1 + eps) - Math.log(1 - eps));
                    linePush[li] = pushCents(-dA / slopeK, k);
                    List<Double> wave = new ArrayList<>();
                    for (int q : pts) {
                        wave.add(Math.round(sign * sh.u[q] / peak * 1e4) / 1e4);
                    }
                    waves.set(li, wave);
                }
            }

            // ----- glyphs and lines
            List<GlyphResult> glyphResults = new ArrayList<>();
            for (int i = 0; i < f.nodes().size(); i++) {
                Node node = f.nodes().get(i);
                if (!node.isGlyph()) continue;
                glyphResults.add(new GlyphResult(node.id(), node.type().symbol(), node.type().note().label(), node.size(),
                        firstPiece + nodePiece[i], influence[i], detune[i], glyphPush[i], node.tunerOctave(),
                        node.tunerOctave() == null ? 1.0 : tunerWear));
            }
            List<LineResult> lineResults = new ArrayList<>();
            for (int li = 0; li < f.lines().size(); li++) {
                Line l = f.lines().get(li);
                lineResults.add(new LineResult(idOf(l.from()), idOf(l.to()), lineLength(li),
                        firstPiece + pointPiece.get(linePoints[li][0]), linePush[li], waves.get(li)));
            }
            notes.add("Not modelled in this version: mana flow, wear and lifetimes (no rule yet for how mana splits at a"
                    + " junction), and which chord makes which effect.");

            PieceResult main = pieceResults.getFirst();
            return new Report(main.silent(), main.hz(), main.cents(), main.note(), main.centsOff(), pieceResults,
                    glyphResults, lineResults, notes);
        }

        /**
         * What each piece is heard to do in a vibration. A separate path floats free, so moving as a whole (its
         * mean displacement along its length) gives it no pitch: only the rest of its motion counts. The battery's
         * piece is held at the battery, so it is left as it is.
         */
        double[] withoutBounce(double[] u) {
            double[] sum = new double[pieces];
            double[] length = new double[pieces];
            for (int li = 0; li < linePoints.length; li++) {
                int[] pts = linePoints[li];
                int c = pointPiece.get(pts[0]);
                for (int s = 0; s + 1 < pts.length; s++) {
                    sum[c] += lineStep[li] * (u[pts[s]] + u[pts[s + 1]]) / 2;
                    length[c] += lineStep[li];
                }
            }
            double[] heard = u.clone();
            for (int i = 0; i < heard.length; i++) {
                int c = pointPiece.get(i);
                if (c != 0 && length[c] > 0) heard[i] -= sum[c] / length[c];
            }
            return heard;
        }

        double peak(double[] u, int piece) {
            double peak = 0;
            for (int i = 0; i < u.length; i++) {
                if (pointPiece.get(i) == piece) peak = Math.max(peak, Math.abs(u[i]));
            }
            return peak;
        }

        static double pushCents(double dkPerLn, double k) {
            return 1200 / Math.log(2) * dkPerLn / k;
        }

        /** For a mode several shapes share, puts all the battery's drive into the first shape. */
        double[][] favourDrive(double k, double[][] basis) {
            int m = basis.length;
            double[] w = new double[m];
            double norm = 0;
            for (int v = 0; v < m; v++) {
                w[v] = fine(k, basis[v])[firstPoint];
                norm += w[v] * w[v];
            }
            norm = Math.sqrt(norm);
            if (norm < 1e-12) return basis;
            double[][] coef = new double[m][];
            coef[0] = new double[m];
            for (int v = 0; v < m; v++) coef[0][v] = w[v] / norm;
            int filled = 1;
            for (int e = 0; e < m && filled < m; e++) {
                double[] c = new double[m];
                c[e] = 1;
                for (int q = 0; q < filled; q++) {
                    double dot = 0;
                    for (int v = 0; v < m; v++) dot += c[v] * coef[q][v];
                    for (int v = 0; v < m; v++) c[v] -= dot * coef[q][v];
                }
                double len = Math.sqrt(Arrays.stream(c).map(x -> x * x).sum());
                if (len < 1e-8) continue;
                for (int v = 0; v < m; v++) c[v] /= len;
                coef[filled++] = c;
            }
            double[][] out = new double[m][size];
            for (int q = 0; q < m; q++) {
                for (int v = 0; v < m; v++) {
                    for (int r = 0; r < size; r++) out[q][r] += coef[q][v] * basis[v][r];
                }
            }
            return out;
        }
    }

    // ------------------------------------------------------------------ linear algebra

    /** Negative pivots of a symmetric matrix by LDL^T without pivoting (its inertia, by Sylvester). */
    static int negativePivots(double[][] a) {
        int n = a.length;
        int negatives = 0;
        // The column is copied out first, so the inner loop runs along two plain arrays (much faster on big boards).
        double[] column = new double[n];
        for (int j = 0; j < n; j++) {
            double d = a[j][j];
            if (d == 0) d = 1e-300;
            if (d < 0) negatives++;
            for (int i = j + 1; i < n; i++) {
                column[i] = a[i][j];
            }
            for (int i = j + 1; i < n; i++) {
                if (column[i] == 0) continue;
                double factor = column[i] / d;
                double[] ai = a[i];
                for (int m = j + 1; m <= i; m++) {
                    ai[m] -= factor * column[m];
                }
            }
        }
        return negatives;
    }

    static double quad(double[][] a, double[] u) {
        double total = 0;
        for (int i = 0; i < u.length; i++) {
            double row = 0;
            for (int j = 0; j < u.length; j++) row += a[i][j] * u[j];
            total += u[i] * row;
        }
        return total;
    }

    static void orthonormalise(double[][] x) {
        for (int v = 0; v < x.length; v++) {
            for (int q = 0; q < v; q++) {
                double dot = 0;
                for (int r = 0; r < x[v].length; r++) dot += x[v][r] * x[q][r];
                for (int r = 0; r < x[v].length; r++) x[v][r] -= dot * x[q][r];
            }
            double len = 0;
            for (double value : x[v]) len += value * value;
            len = Math.sqrt(len);
            for (int r = 0; r < x[v].length; r++) x[v][r] /= len;
        }
    }

    /** LU decomposition with partial pivoting, for inverse iteration on a nearly singular matrix. */
    static final class Lu {
        final double[][] lu;
        final int[] perm;

        Lu(double[][] a) {
            int n = a.length;
            lu = new double[n][];
            for (int i = 0; i < n; i++) lu[i] = a[i].clone();
            perm = new int[n];
            for (int i = 0; i < n; i++) perm[i] = i;
            double scale = 0;
            for (double[] row : a) for (double v : row) scale = Math.max(scale, Math.abs(v));
            for (int c = 0; c < n; c++) {
                int p = c;
                for (int r = c + 1; r < n; r++) {
                    if (Math.abs(lu[r][c]) > Math.abs(lu[p][c])) p = r;
                }
                double[] t = lu[c]; lu[c] = lu[p]; lu[p] = t;
                int ti = perm[c]; perm[c] = perm[p]; perm[p] = ti;
                if (Math.abs(lu[c][c]) < 1e-300 + scale * 1e-18) lu[c][c] = scale * 1e-18 + 1e-300;
                double[] pivot = lu[c];
                for (int r = c + 1; r < n; r++) {
                    double[] row = lu[r];
                    double factor = row[c] / pivot[c];
                    if (factor == 0) continue;
                    row[c] = factor;
                    for (int q = c + 1; q < n; q++) row[q] -= factor * pivot[q];
                }
            }
        }

        double[] solve(double[] b) {
            int n = b.length;
            double[] x = new double[n];
            for (int i = 0; i < n; i++) {
                double s = b[perm[i]];
                for (int j = 0; j < i; j++) s -= lu[i][j] * x[j];
                x[i] = s;
            }
            for (int i = n - 1; i >= 0; i--) {
                double s = x[i];
                for (int j = i + 1; j < n; j++) s -= lu[i][j] * x[j];
                x[i] = s / lu[i][i];
            }
            return x;
        }
    }

    private static double sq(double x) {
        return x * x;
    }
}
