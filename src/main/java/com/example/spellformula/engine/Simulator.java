package com.example.spellformula.engine;

import com.example.spellformula.engine.Formula.Glyph;
import com.example.spellformula.engine.Report.GlyphResult;
import com.example.spellformula.engine.Report.LineResult;
import java.util.ArrayList;
import java.util.List;

/**
 * Works out a formula's steady state under the provisional rules in docs/provisional-physics.md.
 *
 * <p>Order of work: mana flow along the chain, then the hum (the least-tension state of the whole
 * system), then dissonance and wear, then lifetimes.
 */
public final class Simulator {

    private static final double EPSILON = 1e-9;

    private Simulator() {}

    public static Report simulate(Formula formula, Physics p) {
        List<Glyph> glyphs = formula.glyphs();
        int n = glyphs.size();
        Formula.Battery battery = formula.battery();
        List<String> notes = new ArrayList<>();

        // --- Lines: battery -> glyph 0, then glyph i-1 -> glyph i.
        double[] length = new double[n];
        for (int i = 0; i < n; i++) {
            double fromX = i == 0 ? battery.x() : glyphs.get(i - 1).x();
            double fromY = i == 0 ? battery.y() : glyphs.get(i - 1).y();
            length[i] = Math.hypot(glyphs.get(i).x() - fromX, glyphs.get(i).y() - fromY);
        }

        // --- Flow. Work out what the chain needs so every glyph gets its full draw, then supply
        // what the battery can, and send it down the chain; earlier glyphs are served first.
        double[] keep = new double[n];
        double[] draw = new double[n];
        for (int i = 0; i < n; i++) {
            keep[i] = Math.exp(-length[i] / p.get("line.lossLength"));
            draw[i] = p.get("glyph.drawPerSize") * glyphs.get(i).size();
        }
        double demand = 0;
        for (int i = n - 1; i >= 0; i--) {
            demand = (draw[i] + demand) / keep[i];
        }
        double supply = battery.capacity() > 0 ? Math.max(0, Math.min(battery.outputRate(), demand)) : 0;

        double[] arrive = new double[n];
        double[] used = new double[n];
        List<LineResult> lines = new ArrayList<>();
        double flowing = supply;
        double lineLoss = 0;
        double glyphWork = 0;
        double[] coupling = new double[n];
        for (int i = 0; i < n; i++) {
            arrive[i] = flowing * keep[i];
            lineLoss += flowing - arrive[i];
            used[i] = Math.min(arrive[i], draw[i]);
            glyphWork += used[i];
            coupling[i] = i == 0 ? 0 : p.get("line.stiffness") * Math.exp(-length[i] / p.get("line.reach"));
            lines.add(new LineResult(i - 1, i, length[i], flowing, arrive[i], flowing - arrive[i], coupling[i], null));
            flowing = arrive[i] - used[i];
        }
        double leftover = flowing;
        double conservationError = Math.abs(supply - (glyphWork + lineLoss + leftover));
        if (supply < demand - EPSILON) {
            notes.add("The battery can supply " + fmt(supply) + " mana/s but the chain needs " + fmt(demand)
                    + ", so glyphs later in the chain are starved.");
        }

        // --- Loudness: size, reinforced by nearby glyphs of the same note.
        double reach = p.get("neighbour.reach");
        double[] loudness = new double[n];
        for (int i = 0; i < n; i++) {
            double reinforcement = 0;
            for (int j = 0; j < n; j++) {
                if (j != i && glyphs.get(j).type().note() == glyphs.get(i).type().note()) {
                    reinforcement += falloff(distance(glyphs.get(i), glyphs.get(j)), reach);
                }
            }
            loudness[i] = glyphs.get(i).size() * (1 + p.get("reinforce.strength") * reinforcement);
        }

        // --- Pulls. Each glyph pulls its own hum toward its note, weighted by loudness and the mana
        // reaching it. Lines and unconnected neighbours pull hums together.
        double[] pull = new double[n];
        double totalPull = 0;
        for (int i = 0; i < n; i++) {
            pull[i] = p.get("glyph.pull") * loudness[i] * arrive[i];
            totalPull += pull[i];
        }
        double[][] k = new double[n][n];
        for (int i = 1; i < n; i++) {
            k[i - 1][i] = k[i][i - 1] = coupling[i];
        }
        for (int i = 0; i < n; i++) {
            for (int j = i + 2; j < n; j++) {
                double strength = p.get("neighbour.stiffness") * falloff(distance(glyphs.get(i), glyphs.get(j)), reach);
                k[i][j] = k[j][i] = strength;
            }
        }

        double battLeak = battery.leakRate() * battery.capacity();
        Double batteryLife = life(battery.capacity(), supply + battLeak);

        if (n == 0 || totalPull <= EPSILON) {
            notes.add(n == 0 ? "No glyphs: nothing to hum." : "No mana reaches any glyph, so the formula is silent.");
            List<GlyphResult> silentGlyphs = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                Glyph g = glyphs.get(i);
                silentGlyphs.add(new GlyphResult(i, g.type().symbol(), g.type().note().label(), g.size(),
                        loudness[i], arrive[i], used[i], pull[i], null, null, null, null, null, 0, null, null));
            }
            addUnmodelled(notes);
            return new Report(true, null, null, null, null, null, demand, supply, glyphWork, lineLoss, leftover,
                    battLeak, batteryLife, null, batteryLife, 0.0, conservationError < 1e-6, conservationError,
                    silentGlyphs, lines, notes);
        }

        // --- Hum: search every candidate pitch across one octave for the least-tension state.
        Settled best = null;
        double step = Math.max(0.01, p.get("search.stepCents"));
        for (double candidate = 0; candidate < Note.OCTAVE; candidate += step) {
            Settled settled = settle(glyphs, pull, k, candidate);
            if (best == null || settled.energy < best.energy - EPSILON) {
                best = settled;
            }
        }

        double resonance = 0;
        for (int i = 0; i < n; i++) {
            resonance += pull[i] * best.hum[i];
        }
        resonance /= totalPull;

        // --- Push: how much each glyph and line moves the resonance, as the change in cents per
        // unit of relative strength (d resonance / d ln strength), found by nudging it both ways
        // with the settled octave targets held fixed.
        double[] glyphPush = new double[n];
        for (int i = 0; i < n; i++) {
            final int g = i;
            glyphPush[i] = push(pull, k, best.target, (pw, kw, scale) -> pw[g] *= scale);
        }
        for (int i = 1; i < n; i++) {
            final int a = i - 1, b = i;
            double linePush = push(pull, k, best.target, (pw, kw, scale) -> {
                kw[a][b] *= scale;
                kw[b][a] *= scale;
            });
            LineResult old = lines.get(i);
            lines.set(i, new LineResult(old.from(), old.to(), old.length(), old.flowIn(), old.flowOut(), old.loss(),
                    old.coupling(), linePush));
        }
        lines.set(0, withPush(lines.get(0), 0.0));
        // The physics is the same in every octave; report the octave from C4 up to C5.
        double shift = Note.OCTAVE * Math.floor((resonance - Note.C.cents()) / Note.OCTAVE);
        resonance -= shift;

        // --- Dissonance, wear and lifetimes.
        List<GlyphResult> results = new ArrayList<>();
        Double patternLife = null;
        for (int i = 0; i < n; i++) {
            Glyph g = glyphs.get(i);
            double hum = best.hum[i] - shift;
            double detune = hum - g.type().note().nearestOctave(hum);
            double dissonance = p.dissonance((hum - g.type().note().cents()) / 100.0);
            double wearRate = arrive[i] * p.get("wear.perMana") * (1 + p.get("wear.forcing") * dissonance);
            Double glyphLife = life(p.get("glyph.integrityPerSize") * g.size(), wearRate);
            if (glyphLife != null && (patternLife == null || glyphLife < patternLife)) {
                patternLife = glyphLife;
            }
            results.add(new GlyphResult(i, g.type().symbol(), g.type().note().label(), g.size(), loudness[i],
                    arrive[i], used[i], pull[i], Note.hz(hum), Note.name(hum),
                    hum - Note.nearest(hum).nearestOctave(hum), detune, dissonance, wearRate, glyphLife,
                    glyphPush[i]));
        }

        Double run = batteryLife == null ? patternLife
                : patternLife == null ? batteryLife : Math.min(batteryLife, patternLife);
        Double manaOverRun = run == null ? null : supply * run;
        if (run != null && batteryLife != null && run.equals(batteryLife)) {
            notes.add("The battery runs out before any glyph wears out.");
        } else if (run != null) {
            notes.add("A glyph wears out before the battery runs out.");
        }
        double tension = Math.sqrt(best.energy / totalPull);
        addUnmodelled(notes);

        return new Report(false, Note.hz(resonance), resonance, Note.name(resonance),
                resonance - Note.nearest(resonance).nearestOctave(resonance), tension, demand, supply, glyphWork,
                lineLoss, leftover, battLeak, batteryLife, patternLife, run, manaOverRun,
                conservationError < 1e-6, conservationError, results, lines, notes);
    }

    /** A settled state: the local hum at each glyph, the octave each aims for, and the tension left. */
    private record Settled(double[] hum, double[] target, double energy) {}

    /** Scales one element's strength in copies of the pulls and couplings. */
    private interface Nudge {
        void apply(double[] pull, double[][] k, double scale);
    }

    private static final double NUDGE = 0.01;

    /** Central difference of the resonance against the log of one element's strength, in cents. */
    private static double push(double[] pull, double[][] k, double[] target, Nudge nudge) {
        return (resonanceWith(pull, k, target, nudge, 1 + NUDGE) - resonanceWith(pull, k, target, nudge, 1 - NUDGE))
                / (Math.log(1 + NUDGE) - Math.log(1 - NUDGE));
    }

    private static double resonanceWith(double[] pull, double[][] k, double[] target, Nudge nudge, double scale) {
        double[] pw = pull.clone();
        double[][] kw = new double[k.length][];
        for (int i = 0; i < k.length; i++) {
            kw[i] = k[i].clone();
        }
        nudge.apply(pw, kw, scale);
        double[] hum = solve(pw, kw, target);
        double sum = 0, total = 0;
        for (int i = 0; i < pw.length; i++) {
            sum += pw[i] * hum[i];
            total += pw[i];
        }
        return sum / total;
    }

    private static LineResult withPush(LineResult l, Double push) {
        return new LineResult(l.from(), l.to(), l.length(), l.flowIn(), l.flowOut(), l.loss(), l.coupling(), push);
    }

    /**
     * Settles the system for one candidate pitch: each glyph aims for the octave of its note nearest
     * the candidate, the hums are solved for least tension, and the targets are re-checked against
     * the result until they stop changing.
     */
    private static Settled settle(List<Glyph> glyphs, double[] pull, double[][] k, double candidate) {
        int n = glyphs.size();
        double[] target = new double[n];
        for (int i = 0; i < n; i++) {
            target[i] = glyphs.get(i).type().note().nearestOctave(candidate);
        }
        double[] hum = null;
        for (int iteration = 0; iteration < 20; iteration++) {
            hum = solve(pull, k, target);
            boolean changed = false;
            for (int i = 0; i < n; i++) {
                double nearest = glyphs.get(i).type().note().nearestOctave(hum[i]);
                if (nearest != target[i]) {
                    target[i] = nearest;
                    changed = true;
                }
            }
            if (!changed) {
                break;
            }
        }
        double energy = 0;
        for (int i = 0; i < n; i++) {
            energy += pull[i] * sq(hum[i] - target[i]);
            for (int j = i + 1; j < n; j++) {
                energy += k[i][j] * sq(hum[i] - hum[j]);
            }
        }
        return new Settled(hum, target, energy);
    }

    /**
     * Minimises sum(pull_i (h_i - t_i)^2) + sum(k_ij (h_i - h_j)^2) for fixed targets, which is the
     * linear system (W + L) h = W t, with W the pulls and L the coupling Laplacian.
     */
    private static double[] solve(double[] pull, double[][] k, double[] target) {
        int n = pull.length;
        double[][] a = new double[n][n + 1];
        for (int i = 0; i < n; i++) {
            double w = pull[i] + EPSILON;
            a[i][i] += w;
            a[i][n] = w * target[i];
            for (int j = 0; j < n; j++) {
                if (j != i && k[i][j] != 0) {
                    a[i][i] += k[i][j];
                    a[i][j] -= k[i][j];
                }
            }
        }
        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int row = col + 1; row < n; row++) {
                if (Math.abs(a[row][col]) > Math.abs(a[pivot][col])) {
                    pivot = row;
                }
            }
            double[] tmp = a[col];
            a[col] = a[pivot];
            a[pivot] = tmp;
            for (int row = 0; row < n; row++) {
                if (row != col) {
                    double factor = a[row][col] / a[col][col];
                    for (int c = col; c <= n; c++) {
                        a[row][c] -= factor * a[col][c];
                    }
                }
            }
        }
        double[] h = new double[n];
        for (int i = 0; i < n; i++) {
            h[i] = a[i][n] / a[i][i];
        }
        return h;
    }

    private static void addUnmodelled(List<String> notes) {
        notes.add("Not modelled yet: induction across gaps, which chord makes which effect, correction patterns,"
                + " branching, and the battery's charge falling over time.");
    }

    private static double distance(Glyph a, Glyph b) {
        return Math.hypot(a.x() - b.x(), a.y() - b.y());
    }

    /** 1 at zero distance, falling linearly to 0 at the reach. */
    private static double falloff(double distance, double reach) {
        return reach <= 0 ? 0 : Math.max(0, 1 - distance / reach);
    }

    private static Double life(double amount, double ratePerSecond) {
        return ratePerSecond <= EPSILON ? null : amount / ratePerSecond;
    }

    private static double sq(double x) {
        return x * x;
    }

    private static String fmt(double x) {
        return String.format("%.3g", x);
    }
}
