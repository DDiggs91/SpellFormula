package com.example.spellformula.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Finds every vibration of a formula's equations A(k) x = 0 in a range of wavenumbers k.
 *
 * <p>Factoring the whole system is the expensive part, so it is done at only a few dozen wavenumbers
 * ("shifts"), and each factoring is used for every vibration near its shift. From it comes a small
 * set of shapes (a basis) that the nearby vibrations are made of, and the system seen through that
 * basis is only some tens of equations. The search (count the negative pivots at each scan step, then
 * halve the steps where the count changes) runs on those small systems.
 *
 * <p>Nothing is taken on trust. Each vibration found is put back into the whole system, and what is
 * left over is added to the basis until it is negligible. Then the whole system's own negative pivots
 * at neighbouring shifts must differ by exactly the vibrations found between them. If a stretch
 * cannot pass, it is searched with the whole system, step by step.
 */
final class Vibrations {

    /** The system: A(k) = line terms(k) + diagonal pulls of the glyphs(k) + fixed (the links). */
    interface System {
        int size();

        /** The part that does not depend on k: size × size, symmetric, row after row. */
        double[] fixed();

        /** Line pieces: ends a and b (rows, -1 for the still battery end) and length h, with k × h below pi. */
        int[] endA();

        int[] endB();

        double[] length();

        /** The row of each glyph. */
        int[] glyphRow();

        /** A glyph's term on the diagonal at k. */
        double glyphPull(int glyph, double k);

        /** The wavenumbers where a glyph's pull has a corner (the edges of an octave tuner), or none. */
        double[] glyphCorners(int glyph);
    }

    /** A vibration: its wavenumber and its shapes (more than one when several share the wavenumber). */
    record Mode(double k, double[][] shapes, int change) {}

    /** Vibrations closer than this are taken as one shared by several shapes. */
    private static final double SAME = 1e-11;
    /** A shape is accepted when the whole system would change it by less than this. */
    private static final double SETTLED = 1e-9;
    /** A shape the whole system would change by more than this is not a vibration at all. */
    private static final double FIGMENT = Double.parseDouble(java.lang.System.getProperty("fig", "0.3"));
    /** About how many vibrations one shift should serve. */
    private static final double PER_SHIFT = Double.parseDouble(java.lang.System.getProperty("per", "5"));
    /** The widest stretch one shift serves, as a ratio of wavenumbers: the glyphs' pull repeats every octave. */
    private static final double WIDEST_RATIO = 1.35;

    private final System system;
    private final int n;
    private final double[] fixed;
    private final int[] endA, endB, glyphRow;
    private final double[] length;
    private final double[] grid;
    private final SolveLog log;

    /** @param grid the scan steps, rising; one count is made at each */
    Vibrations(System system, double[] grid, SolveLog log) {
        this.system = system;
        this.grid = grid;
        this.log = log;
        n = system.size();
        fixed = system.fixed();
        endA = system.endA();
        endB = system.endB();
        length = system.length();
        glyphRow = system.glyphRow();
    }

    List<Mode> find() {
        double total = Arrays.stream(length).sum();
        // On average a line of length L has L / pi vibrations per unit of k.
        double width = PER_SHIFT * Math.PI / total;
        List<int[]> stretches = new ArrayList<>();
        int last = grid.length - 1;
        for (int from = 0; from < last;) {
            double end = Math.min(grid[from] + width, grid[from] * WIDEST_RATIO);
            int to = from + 1;
            while (to < last && grid[to + 1] <= end) to++;
            stretches.add(new int[] {from, to});
            from = to;
        }
        List<Stretch> found = new ArrayList<>(IntStream.range(0, stretches.size()).parallel()
                .mapToObj(i -> new Stretch(stretches.get(i)[0], stretches.get(i)[1], 0)).toList());
        // The whole system's count between shifts must agree with what was found there.
        for (int attempt = 1; attempt <= 3; attempt++) {
            boolean[] doubtful = doubtful(found);
            int round = attempt;
            List<Integer> again = IntStream.range(0, found.size()).filter(i -> doubtful[i]).boxed().toList();
            if (again.isEmpty()) break;
            List<Stretch> redone = again.parallelStream()
                    .map(i -> new Stretch(found.get(i).from, found.get(i).to, round)).toList();
            for (int i = 0; i < again.size(); i++) found.set(again.get(i), redone.get(i));
        }
        if (java.lang.System.getProperty("dbg") != null) for (Stretch t : found) java.lang.System.out.printf("%d-%d k%.3f neg%d chg %d %d modes %d m %d rounds %d nodes %d settled %b worst %.1e t %.0f/%.0f ms%s%n", t.from, t.to, t.shift, t.negatives, t.changeBeforeShift, t.changeAfterShift, t.modes.size(), t.m, t.rounds, t.nodes.length, t.settled, t.worstSeen, t.t1/1e6, t.t2/1e6, t.hist); //DBG
        boolean[] doubtful = doubtful(found);
        List<Mode> modes = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            modes.addAll(doubtful[i] ? stepByStep(found.get(i).from, found.get(i).to) : found.get(i).modes);
        }
        return modes;
    }

    private boolean[] doubtful(List<Stretch> found) {
        boolean[] doubtful = new boolean[found.size()];
        for (int i = 0; i < found.size(); i++) {
            Stretch s = found.get(i);
            doubtful[i] |= !s.settled;
            if (i + 1 == found.size()) break;
            Stretch t = found.get(i + 1);
            if (s.changeAfterShift + t.changeBeforeShift != t.negatives - s.negatives) {
                doubtful[i] = doubtful[i + 1] = true;
            }
        }
        // The ends of the range have no neighbour to check against.
        doubtful[0] |= found.getFirst().changeBeforeShift != found.getFirst().negatives - negatives(grid[0]);
        doubtful[found.size() - 1] |= found.getLast().changeAfterShift != negatives(grid[grid.length - 1]) - found.getLast().negatives;
        return doubtful;
    }

    // ------------------------------------------------------------------ one stretch of the range

    /** The vibrations between two scan steps, found through one factoring. */
    private final class Stretch {
        final int from, to;
        final double shift;
        final int negatives;             // of the whole system at the shift
        final List<Mode> modes = new ArrayList<>();
        int changeBeforeShift, changeAfterShift;   // how the found vibrations change the count
        boolean settled; int rounds; double t0 = java.lang.System.nanoTime(), t1, t2, worstSeen; String hist = ""; //DBG

        // The basis: orthonormal shapes, and the fixed part of the system applied to each.
        private final List<double[]> basis = new ArrayList<>();
        private final List<double[]> fixedBasis = new ArrayList<>();
        private final double[] nodes;    // wavenumbers where the line terms are worked out, to interpolate between
        private final double[] nodeWeight;
        private double[][] linesAt = {}; // per node: the line terms seen through the basis
        private double[] fixedSmall = {};
        private final int[] cornered;    // glyphs too rough here to interpolate
        private int m;                   // size of the small system the arrays above are for

        Stretch(int from, int to, int attempt) {
            this.from = from;
            this.to = to;
            double lo = grid[from], hi = grid[to];
            shift = lo + (hi - lo) * (0.5 + 0.013 * attempt);
            Factored whole = new Factored(matrix(shift), n);
            log.solved();
            negatives = whole.negatives;

            t1 = java.lang.System.nanoTime() - t0; //DBG
            double half = (hi - lo) / 2;
            cornered = IntStream.range(0, glyphRow.length)
                    .filter(g -> Arrays.stream(system.glyphCorners(g)).anyMatch(c -> c > lo && c < hi)).toArray();
            int count = 5;
            while (count < 60 && interpolationError(lo, half, count) > 1e-14) count++;
            nodes = chebyshev(lo, half, count);
            nodeWeight = chebyshevWeights(count);
            search(whole, attempt);
            t2 = java.lang.System.nanoTime() - t0; //DBG
        }

        private void search(Factored whole, int attempt) {
            java.util.SplittableRandom random = new java.util.SplittableRandom(41 + 7919L * from + attempt);
            double expected = Arrays.stream(length).sum() * (grid[to] - grid[from]) / Math.PI;
            int block = Integer.getInteger("blk", 1) << attempt;
            int target = Math.min(n, (int) Math.ceil((Double.parseDouble(java.lang.System.getProperty("mul", "2.2")) * expected + Integer.getInteger("base", 24)) * (1 + 0.5 * attempt)));
            // Repeatedly solving with the factored system draws any start toward the vibrations nearest the shift.
            double[] lineDiagonal = new double[n], lineOff = new double[length.length];
            slope(shift, lineDiagonal, lineOff);
            List<double[]> fresh = new ArrayList<>();
            for (int b = 0; b < block; b++) {
                double[] v = new double[n];
                for (int i = 0; i < n; i++) v[i] = random.nextDouble() - 0.5;
                whole.solve(v);
                fresh.add(v);
            }
            if (Boolean.getBoolean("gl")) {
                for (int row : Arrays.stream(glyphRow).distinct().toArray()) {
                    double[] v = new double[n];
                    v[row] = 1;
                    whole.solve(v);
                    add(v);
                }
                target = Math.min(n, target + basis.size());
            }
            while (true) {
                List<double[]> added = new ArrayList<>();
                for (double[] v : fresh) {
                    if (basis.size() < target && add(v)) added.add(basis.getLast());
                }
                if (basis.size() >= target || added.isEmpty()) break;
                fresh.clear();
                for (double[] v : added) {
                    double[] w = new double[n];
                    applyLines(lineDiagonal, lineOff, v, w);
                    whole.solve(w);
                    fresh.add(w);
                }
            }
            for (int round = 0; round < 12; round++) {
                shrink();
                searchSmall();
                // What the whole system makes of each shape: zero for a true vibration.
                double worst = 0; rounds = round + 1;
                List<double[]> missing = new ArrayList<>();
                List<Mode> good = new ArrayList<>();
                for (Mode mode : modes) {
                    double modeWorst = 0;
                    List<double[]> modeRest = new ArrayList<>();
                    terms(mode.k, lineDiagonal, lineOff);
                    for (double[] shape : mode.shapes) {
                        double[] rest = new double[n];
                        applyLines(lineDiagonal, lineOff, shape, rest);
                        double[] y = seen(shape);
                        for (int c = 0; c < m; c++) axpy(y[c], fixedBasis.get(c), rest);
                        whole.solve(rest);
                        double off = Math.sqrt(dot(rest, rest) / dot(shape, shape));
                        modeWorst = Math.max(modeWorst, off);
                        if (off > SETTLED / 10) modeRest.add(rest);
                    }
                    // Far from a vibration of the whole system: a figment of the small one. The counts will tell.
                    if (modeWorst > FIGMENT) continue;
                    good.add(mode);
                    worst = Math.max(worst, modeWorst);
                    missing.addAll(modeRest);
                }
                worstSeen = worst; hist += String.format(" %d:%.0e(%d)", m, worst, modes.size()); //DBG
                if (worst <= SETTLED) {
                    modes.clear();
                    modes.addAll(good);
                    for (Mode mode : good) {
                        if (mode.k <= shift) changeBeforeShift += mode.change;
                        else changeAfterShift += mode.change;
                    }
                    settled = true;
                    return;
                }
                boolean grew = false;
                for (double[] v : missing) grew |= add(v);
                if (!grew) return;
            }
        }

        /** A shape's coordinates in the basis. */
        private double[] seen(double[] shape) {
            double[] y = new double[m];
            for (int c = 0; c < m; c++) y[c] = dot(basis.get(c), shape);
            return y;
        }

        /** Adds the part of a shape the basis lacks. */
        private boolean add(double[] v) {
            double before = Math.sqrt(dot(v, v));
            if (!(before > 0) || basis.size() >= n) return false;
            scale(v, 1 / before);
            for (int pass = 0; pass < 2; pass++) {
                for (double[] b : basis) axpy(-dot(b, v), b, v);
            }
            double left = Math.sqrt(dot(v, v));
            if (left < 1e-12) return false;
            scale(v, 1 / left);
            for (double[] b : basis) axpy(-dot(b, v), b, v);
            scale(v, 1 / Math.sqrt(dot(v, v)));
            basis.add(v);
            double[] f = new double[n];
            applyFixed(v, f);
            fixedBasis.add(f);
            return true;
        }

        /** Brings the small system up to date with the basis. */
        private void shrink() {
            int old = m;
            m = basis.size();
            double[] grown = new double[m * m];
            for (int i = 0; i < m; i++) {
                for (int j = 0; j <= i; j++) {
                    grown[i * m + j] = i < old ? fixedSmall[i * old + j] : dot(basis.get(i), fixedBasis.get(j));
                }
            }
            fixedSmall = grown;
            double[] diagonal = new double[n], off = new double[length.length], w = new double[n];
            double[][] lines = new double[nodes.length][];
            for (int q = 0; q < nodes.length; q++) {
                lineTerms(nodes[q], diagonal, off);
                for (int g = 0, c = 0; g < glyphRow.length; g++) {
                    if (c < cornered.length && cornered[c] == g) c++;
                    else diagonal[glyphRow[g]] += system.glyphPull(g, nodes[q]);
                }
                double[] s = new double[m * m];
                for (int i = 0; i < m; i++) {
                    if (i < old) {
                        java.lang.System.arraycopy(linesAt[q], i * old, s, i * m, i + 1);
                        continue;
                    }
                    Arrays.fill(w, 0);
                    applyLines(diagonal, off, basis.get(i), w);
                    for (int j = 0; j <= i; j++) s[i * m + j] = dot(w, basis.get(j));
                }
                lines[q] = s;
            }
            linesAt = lines;
        }

        /** The small system at k, lower half. */
        private void small(double k, double[] a) {
            java.lang.System.arraycopy(fixedSmall, 0, a, 0, m * m);
            double[] weight = interpolation(nodes, nodeWeight, k);
            int q = 0;
            for (; q + 3 < nodes.length; q += 4) {
                double w0 = weight[q], w1 = weight[q + 1], w2 = weight[q + 2], w3 = weight[q + 3];
                double[] l0 = linesAt[q], l1 = linesAt[q + 1], l2 = linesAt[q + 2], l3 = linesAt[q + 3];
                for (int i = 0; i < a.length; i++) a[i] += w0 * l0[i] + w1 * l1[i] + w2 * l2[i] + w3 * l3[i];
            }
            for (; q < nodes.length; q++) axpy(weight[q], linesAt[q], a);
            for (int c = 0; c < cornered.length; c++) {
                double pull = system.glyphPull(cornered[c], k);
                if (pull == 0) continue;
                double[] at = glyphSeen[c];
                for (int i = 0; i < m; i++) {
                    double f = pull * at[i];
                    for (int j = 0, r = i * m; j <= i; j++) a[r + j] += f * at[j];
                }
            }
        }

        private double[][] glyphSeen;
        private double[] work, column;

        private int smallCount(double k) {
            small(k, work);
            return negativePivots(work, m, column, null);
        }

        private void searchSmall() {
            glyphSeen = new double[cornered.length][m];
            for (int c = 0; c < cornered.length; c++) {
                for (int i = 0; i < m; i++) glyphSeen[c][i] = basis.get(i)[glyphRow[cornered[c]]];
            }
            work = new double[m * m];
            column = new double[m];
            modes.clear();
            int before = smallCount(grid[from]);
            for (int i = from; i < to; i++) {
                int after = smallCount(grid[i + 1]);
                split(grid[i], before, grid[i + 1], after);
                before = after;
            }
        }

        private void split(double a, int ca, double b, int cb) {
            if (ca == cb) return;
            if (b - a < SAME) {
                modes.add(new Mode(b, shapes(b, Math.abs(cb - ca)), cb - ca));
                return;
            }
            if (Math.abs(cb - ca) == 1 && homeIn(a, ca, b, cb)) return;
            double middle = (a + b) / 2;
            int cm = smallCount(middle);
            split(a, ca, middle, cm);
            split(middle, cm, b, cb);
        }

        /**
         * Goes straight for the one vibration between a and b: improves the shape and the wavenumber in
         * turn, then checks with two counts that it has it to within {@link #SAME}. False when it did not work.
         */
        private boolean homeIn(double a, int ca, double b, int cb) {
            double k = (a + b) / 2;
            double[] y = new double[m], ry = new double[m];
            for (int i = 0; i < m; i++) y[i] = 1 + 0.5 * Math.sin(1.618 * (i + 1));
            double[] up = new double[m * m], down = new double[m * m], d = new double[m];
            for (int step = 0; step < 9; step++) {
                small(k, work);
                double[] whole = work.clone();
                negativePivots(work, m, column, d);
                for (int turn = 0; turn < (step == 0 ? 2 : 1); turn++) {
                    solveSmall(work, d, m, y);
                    scale(y, 1 / Math.sqrt(dot(y, y)));
                }
                double dk = 1e-5 * k;
                small(k + dk, up);
                small(k - dk, down);
                double slope = (quad(up, m, y) - quad(down, m, y)) / (2 * dk);
                double move = -quad(whole, m, y) / slope;
                if (!(k + move > a && k + move < b)) return false;
                k += move;
                if (Math.abs(move) < SAME / 4) {
                    double lo = Math.max(a, k - SAME / 2), hi = Math.min(b, k + SAME / 2);
                    if (smallCount(lo) != ca || smallCount(hi) != cb) return false;
                    double[] x = new double[n];
                    for (int c = 0; c < m; c++) axpy(y[c], basis.get(c), x);
                    modes.add(new Mode(k, new double[][] {x}, cb - ca));
                    return true;
                }
            }
            return false;
        }

        private double[][] shapes(double k, int howMany) {
            small(k, work);
            double[][] y = nullShapes(work, m, howMany);
            double[][] x = new double[howMany][n];
            for (int v = 0; v < howMany; v++) {
                for (int c = 0; c < m; c++) axpy(y[v][c], basis.get(c), x[v]);
            }
            return x;
        }
    }

    // ------------------------------------------------------------------ the whole system

    /** The line terms at k: what goes on the diagonal, and what joins each piece's two ends. */
    private void lineTerms(double k, double[] diagonal, double[] off) {
        Arrays.fill(diagonal, 0);
        for (int e = 0; e < length.length; e++) {
            double s = Math.sin(k * length[e]), c = Math.cos(k * length[e]);
            if (endA[e] >= 0) diagonal[endA[e]] -= k * c / s;
            if (endB[e] >= 0) diagonal[endB[e]] -= k * c / s;
            off[e] = k / s;
        }
    }

    /** The same with the glyphs' pulls. */
    private void terms(double k, double[] diagonal, double[] off) {
        lineTerms(k, diagonal, off);
        for (int g = 0; g < glyphRow.length; g++) diagonal[glyphRow[g]] += system.glyphPull(g, k);
    }

    /** How fast the terms change with k. */
    private void slope(double k, double[] diagonal, double[] off) {
        Arrays.fill(diagonal, 0);
        for (int e = 0; e < length.length; e++) {
            double h = length[e], s = Math.sin(k * h), c = Math.cos(k * h);
            double d = -c / s + k * h / (s * s);
            if (endA[e] >= 0) diagonal[endA[e]] += d;
            if (endB[e] >= 0) diagonal[endB[e]] += d;
            off[e] = (1 - k * h * c / s) / s;
        }
        double dk = 1e-6 * k;
        for (int g = 0; g < glyphRow.length; g++) {
            diagonal[glyphRow[g]] += (system.glyphPull(g, k + dk) - system.glyphPull(g, k - dk)) / (2 * dk);
        }
    }

    private void applyLines(double[] diagonal, double[] off, double[] x, double[] y) {
        for (int i = 0; i < n; i++) y[i] += diagonal[i] * x[i];
        for (int e = 0; e < off.length; e++) {
            int a = endA[e], b = endB[e];
            if (a < 0 || b < 0) continue;
            y[a] += off[e] * x[b];
            y[b] += off[e] * x[a];
        }
    }

    private void applyFixed(double[] x, double[] y) {
        int i = 0;
        for (; i + 3 < n; i += 4) {
            axpy4(x[i], x[i + 1], x[i + 2], x[i + 3], fixed, i * n, n, y);
        }
        for (; i < n; i++) {
            double f = x[i];
            for (int j = 0, r = i * n; j < n; j++) y[j] += f * fixed[r + j];
        }
    }

    private double[] matrix(double k) {
        double[] a = fixed.clone();
        double[] diagonal = new double[n], off = new double[length.length];
        terms(k, diagonal, off);
        for (int i = 0; i < n; i++) a[i * n + i] += diagonal[i];
        for (int e = 0; e < off.length; e++) {
            int p = endA[e], q = endB[e];
            if (p < 0 || q < 0) continue;
            a[p * n + q] += off[e];
            a[q * n + p] += off[e];
        }
        return a;
    }

    private int negatives(double k) {
        log.solved();
        return new Factored(matrix(k), n).negatives;
    }

    /** The slow, sure way: the same search with the whole system at every step. */
    private List<Mode> stepByStep(int from, int to) {
        return IntStream.range(from, to).parallel().mapToObj(i -> {
            List<Mode> here = new ArrayList<>();
            splitWhole(grid[i], negatives(grid[i]), grid[i + 1], negatives(grid[i + 1]), here);
            return here;
        }).flatMap(List::stream).toList();
    }

    private void splitWhole(double a, int ca, double b, int cb, List<Mode> found) {
        if (ca == cb) return;
        if (b - a < SAME) {
            log.solved();
            found.add(new Mode(b, nullShapes(matrix(b), n, Math.abs(cb - ca)), cb - ca));
            return;
        }
        double middle = (a + b) / 2;
        int cm = negatives(middle);
        splitWhole(a, ca, middle, cm, found);
        splitWhole(middle, cm, b, cb, found);
    }

    // ------------------------------------------------------------------ linear algebra

    /**
     * A symmetric matrix as L D Lᵀ, without pivoting. Worked in blocks so most of the arithmetic is
     * long runs over memory already at hand. The unit lower half holds L and the upper half Lᵀ, so both
     * directions of a solve run along rows.
     */
    static final class Factored {
        private static final int BLOCK = 48;
        private final int n;
        private final double[] a;
        private final double[] d;
        int negatives;

        /** Takes over the array. */
        Factored(double[] a, int n) {
            this.a = a;
            this.n = n;
            d = new double[n];
            for (int p = 0; p < n; p += BLOCK) {
                int end = Math.min(n, p + BLOCK);
                // The block's own rows: after this, row q holds D Lᵀ to the right of the diagonal.
                for (int q = p; q < end; q++) {
                    int rq = q * n;
                    double pivot = a[rq + q];
                    if (pivot == 0) pivot = 1e-300;
                    d[q] = pivot;
                    if (pivot < 0) negatives++;
                    for (int i = q + 1; i < end; i++) {
                        double f = -a[rq + i] / pivot;
                        if (f == 0) continue;
                        axpy(f, a, rq + i, a, i * n + i, n - i);
                    }
                }
                // The rows below, right of their own diagonal.
                for (int i = end; i < n; i++) {
                    int q = p;
                    for (; q + 7 < end; q += 8) {
                        eliminate8(a, n, q, i, d);
                    }
                    for (; q < end; q++) {
                        double f = -a[q * n + i] / d[q];
                        if (f != 0) axpy(f, a, q * n + i, a, i * n + i, n - i);
                    }
                }
            }
            for (int q = 0; q < n; q++) {
                double f = 1 / d[q];
                for (int i = q + 1, r = q * n; i < n; i++) a[r + i] *= f;
            }
            for (int bi = 0; bi < n; bi += 32) {
                for (int bj = bi; bj < n; bj += 32) {
                    for (int i = bi; i < Math.min(n, bi + 32); i++) {
                        for (int j = Math.max(i + 1, bj); j < Math.min(n, bj + 32); j++) a[j * n + i] = a[i * n + j];
                    }
                }
            }
        }

        private static void eliminate8(double[] a, int n, int q, int i, double[] d) {
            int r0 = q * n + i, r = i * n + i, count = n - i;
            double f0 = a[r0] / d[q], f1 = a[r0 + n] / d[q + 1], f2 = a[r0 + 2 * n] / d[q + 2], f3 = a[r0 + 3 * n] / d[q + 3];
            double f4 = a[r0 + 4 * n] / d[q + 4], f5 = a[r0 + 5 * n] / d[q + 5], f6 = a[r0 + 6 * n] / d[q + 6], f7 = a[r0 + 7 * n] / d[q + 7];
            int r1 = r0 + n, r2 = r1 + n, r3 = r2 + n, r4 = r3 + n, r5 = r4 + n, r6 = r5 + n, r7 = r6 + n;
            for (int j = 0; j < count; j++) {
                a[r + j] -= f0 * a[r0 + j] + f1 * a[r1 + j] + f2 * a[r2 + j] + f3 * a[r3 + j]
                        + f4 * a[r4 + j] + f5 * a[r5 + j] + f6 * a[r6 + j] + f7 * a[r7 + j];
            }
        }

        void solve(double[] x) {
            for (int q = 0; q < n; q++) {
                if (x[q] != 0) axpy(-x[q], a, q * n + q + 1, x, q + 1, n - q - 1);
            }
            for (int q = 0; q < n; q++) x[q] /= d[q];
            for (int q = n - 1; q > 0; q--) {
                axpy(-x[q], a, q * n, x, 0, q);
            }
        }
    }

    /** Negative pivots of a small symmetric matrix given by its lower half, which is used up. */
    private static int negativePivots(double[] a, int n, double[] column, double[] pivots) {
        int negatives = 0;
        for (int j = 0; j < n; j++) {
            double d = a[j * n + j];
            if (d == 0) d = 1e-300;
            if (d < 0) negatives++;
            for (int i = j + 1; i < n; i++) column[i] = a[i * n + j];
            if (pivots != null) {
                pivots[j] = d;
                for (int i = j + 1; i < n; i++) a[i * n + j] = column[i] / d;
            }
            for (int i = j + 1; i < n; i++) {
                double f = column[i] / d;
                for (int m = j + 1, r = i * n; m <= i; m++) a[r + m] -= f * column[m];
            }
        }
        return negatives;
    }

    /** The shapes a nearly singular symmetric matrix (its lower half) nearly cancels, by inverse iteration. */
    private static double[][] nullShapes(double[] lower, int n, int howMany) {
        double[][] a = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j <= i; j++) a[i][j] = a[j][i] = lower[i * n + j];
        }
        double[][] x = new double[howMany][n];
        for (int v = 0; v < howMany; v++) {
            for (int r = 0; r < n; r++) {
                x[v][r] = 1 + 0.5 * Math.sin(1.618 * (r + 1) * (v + 1)) + 0.25 * Math.cos(0.7 * r * (v + 2));
            }
        }
        Simulator.Lu lu = new Simulator.Lu(a);
        for (int iteration = 0; iteration < 3; iteration++) {
            for (int v = 0; v < howMany; v++) x[v] = lu.solve(x[v]);
            Simulator.orthonormalise(x);
        }
        return x;
    }

    /** Solves with a small matrix that negativePivots has factored. */
    private static void solveSmall(double[] l, double[] d, int n, double[] x) {
        for (int i = 0; i < n; i++) {
            double s = x[i];
            for (int j = 0, r = i * n; j < i; j++) s -= l[r + j] * x[j];
            x[i] = s;
        }
        for (int i = n - 1; i >= 0; i--) {
            double s = x[i] / d[i];
            for (int j = i + 1; j < n; j++) s -= l[j * n + i] * x[j];
            x[i] = s;
        }
    }

    /** xᵀ A x from A's lower half. */
    private static double quad(double[] a, int n, double[] x) {
        double sum = 0;
        for (int i = 0; i < n; i++) {
            double row = a[i * n + i] * x[i] / 2;
            for (int j = 0, r = i * n; j < i; j++) row += a[r + j] * x[j];
            sum += 2 * row * x[i];
        }
        return sum;
    }

    // ---------- interpolating between wavenumbers (Chebyshev points, barycentric form)

    private static double[] chebyshev(double lo, double half, int count) {
        return IntStream.range(0, count).mapToDouble(q -> lo + half * (1 + Math.cos(Math.PI * (q + 0.5) / count))).toArray();
    }

    private static double[] chebyshevWeights(int count) {
        return IntStream.range(0, count).mapToDouble(q -> (q % 2 == 0 ? 1 : -1) * Math.sin(Math.PI * (q + 0.5) / count)).toArray();
    }

    /** How much of the value at each node goes into the value at k. */
    private static double[] interpolation(double[] nodes, double[] nodeWeight, double k) {
        double[] w = new double[nodes.length];
        double sum = 0;
        for (int q = 0; q < nodes.length; q++) {
            double d = k - nodes[q];
            if (d == 0) {
                Arrays.fill(w, 0);
                w[q] = 1;
                return w;
            }
            w[q] = nodeWeight[q] / d;
            sum += w[q];
        }
        for (int q = 0; q < nodes.length; q++) w[q] /= sum;
        return w;
    }

    /** The error of interpolating the hardest line term and a glyph-like pull over a stretch, tried at a few points. */
    private double interpolationError(double lo, double half, int count) {
        double h = Arrays.stream(length).max().orElseThrow();
        double[] nodes = chebyshev(lo, half, count), weights = chebyshevWeights(count);
        java.util.function.DoubleUnaryOperator line = k -> k * h / Math.tan(k * h);
        java.util.function.DoubleUnaryOperator sine = k -> Math.sin(2 * Math.PI * Math.log(k / lo) / Math.log(2));
        java.util.function.DoubleUnaryOperator cosine = k -> Math.cos(2 * Math.PI * Math.log(k / lo) / Math.log(2));
        double worst = 0;
        for (int t = 0; t < 7; t++) {
            double k = lo + 2 * half * (t + 0.37) / 7;
            double[] w = interpolation(nodes, weights, k);
            for (var f : List.of(line, sine, cosine)) {
                double sum = -f.applyAsDouble(k);
                for (int q = 0; q < count; q++) sum += w[q] * f.applyAsDouble(nodes[q]);
                worst = Math.max(worst, Math.abs(sum));
            }
        }
        return worst / 4;
    }

    private static double dot(double[] a, double[] b) {
        double s0 = 0, s1 = 0, s2 = 0, s3 = 0;
        int i = 0;
        for (; i + 3 < a.length; i += 4) {
            s0 += a[i] * b[i];
            s1 += a[i + 1] * b[i + 1];
            s2 += a[i + 2] * b[i + 2];
            s3 += a[i + 3] * b[i + 3];
        }
        for (; i < a.length; i++) s0 += a[i] * b[i];
        return s0 + s1 + s2 + s3;
    }

    private static void scale(double[] x, double f) {
        for (int i = 0; i < x.length; i++) x[i] *= f;
    }

    private static void axpy(double f, double[] x, double[] y) {
        for (int i = 0; i < y.length; i++) y[i] += f * x[i];
    }

    private static void axpy(double f, double[] x, int xAt, double[] y, int yAt, int count) {
        for (int i = 0; i < count; i++) y[yAt + i] += f * x[xAt + i];
    }

    private static void axpy4(double f0, double f1, double f2, double f3, double[] x, int at, int n, double[] y) {
        int a1 = at + n, a2 = a1 + n, a3 = a2 + n;
        for (int j = 0; j < n; j++) {
            y[j] += f0 * x[at + j] + f1 * x[a1 + j] + f2 * x[a2 + j] + f3 * x[a3 + j];
        }
    }
}
