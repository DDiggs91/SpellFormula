package com.example.spellformula.benchmark;

import com.example.spellformula.benchmark.Reference.Difference;
import com.example.spellformula.engine.Physics;
import com.example.spellformula.engine.Report;
import com.example.spellformula.engine.SolveLog;
import com.example.spellformula.engine.SolveLog.Stage;
import com.example.spellformula.format.BoardSimulator;
import com.example.spellformula.format.FormulaDocument;
import com.example.spellformula.format.FormulaFormat;
import com.sun.management.OperatingSystemMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Times the solver on the benchmark formulas and checks its answers against the original solver's.
 * Run it with tools/benchmark.sh, which explains the options. Each formula is timed in a Java process
 * of its own, so one formula's warm-up cannot help or hurt another.
 */
public final class SolverBenchmark {

    private static final String MAIN = "Circuit plate";
    private static final Path FOLDER = Path.of("engine/src/test/resources/benchmark");
    private static final Path DOC = Path.of("docs/solver-trials.md");
    private static final String SUMMARY_END = "<!-- benchmark: new summary rows go above this line -->";
    private static final OperatingSystemMXBean SYSTEM =
            (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();

    /** Repeats go on until this much time or this many runs, whichever is first, but never below the least. */
    private static final double ENOUGH_SECONDS = 6;
    private static final int MOST_RUNS = 15;

    /** One simulation. cpu is processor time summed over all cores. */
    record Run(double seconds, double cpu, double[] stages) {}

    /** One formula's timing. The runs keep their order; the first includes Java's warm-up. */
    record Timing(String name, int nodes, int rows, int vibrations, long[] solves, List<Run> runs, Difference difference) {
        Run typical() {
            List<Run> sorted = settled().stream().sorted((a, b) -> Double.compare(a.seconds, b.seconds)).toList();
            return sorted.get((sorted.size() - 1) / 2);
        }

        /** The runs after the warm-up, if there are enough to leave the first out. */
        List<Run> settled() {
            return runs.size() > 2 ? runs.subList(1, runs.size()) : runs;
        }

        String range() {
            return settled().size() < 2 ? "one run"
                    : seconds(settled().stream().mapToDouble(Run::seconds).min().orElseThrow()) + "–"
                            + seconds(settled().stream().mapToDouble(Run::seconds).max().orElseThrow()) + ", " + settled().size() + " runs";
        }
    }

    private SolverBenchmark() {}

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--child")) {
            child(args[1], Integer.parseInt(args[2]), Path.of(args[3]), args.length > 4);
            return;
        }
        String record = null, note = null, only = null;
        boolean full = false, saveReference = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--record" -> record = args[++i];
                case "--note" -> note = args[++i];
                case "--only" -> only = args[++i];
                case "--all" -> full = true;
                case "--save-reference" -> saveReference = true;
                default -> throw new IllegalArgumentException("Unknown option " + args[i]);
            }
        }
        if (record != null && only != null) {
            throw new IllegalArgumentException("--record needs every formula, so it cannot go with --only");
        }
        full |= record != null;
        List<String> names = only != null ? List.of(only) : full || saveReference ? names() : List.of(MAIN);

        double busy = busy();
        if (busy > 0.1) {
            System.out.printf("Warning: other programs are using %.0f%% of the processor, so times will be too long.%n", busy * 100);
            if (record != null) {
                System.out.println("Not recording a trial on a busy machine. Try again when it is quiet.");
                System.exit(2);
            }
        }
        List<Timing> normal = new ArrayList<>(), limited = new ArrayList<>();
        for (String name : names) {
            normal.add(inOwnJava(name, false, saveReference));
        }
        // The way spring-boot:run starts Java by default.
        if (full) {
            for (String name : names) {
                limited.add(inOwnJava(name, true, false));
            }
        }
        System.out.println();
        System.out.print(table(normal, limited));
        System.out.println();
        System.out.print(stages(normal.stream().filter(t -> t.name.equals(MAIN) || names.size() == 1).toList()));
        List<Timing> all = new ArrayList<>(normal);
        all.addAll(limited);
        all.forEach(t -> t.difference.problems().forEach(p -> System.out.println("DIFFERENT " + t.name + ": " + p)));
        if (record != null) {
            record(record, note, normal, limited, busy);
            System.out.println("\nRecorded in " + DOC);
        }
        System.exit(all.stream().allMatch(t -> t.difference.same()) ? 0 : 1);
    }

    private static List<String> names() throws IOException {
        try (var files = Files.list(FOLDER.resolve("formulas"))) {
            return files.map(p -> p.getFileName().toString().replace(".json", "")).sorted().toList();
        }
    }

    /** How much of the processor is in use before we start, 0 to 1. */
    private static double busy() throws InterruptedException {
        SYSTEM.getCpuLoad();
        Thread.sleep(2000);
        return Math.max(0, SYSTEM.getCpuLoad());
    }

    // ---------- timing

    private static Timing inOwnJava(String name, boolean limited, boolean saveReference) throws Exception {
        System.out.printf("%-20s %-8s ", name, limited ? "limited" : "normal");
        System.out.flush();
        Path out = Files.createTempFile("solver-benchmark", ".json");
        try {
            List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
            if (limited) command.add("-XX:TieredStopAtLevel=1");
            command.addAll(List.of("-cp", System.getProperty("java.class.path"), SolverBenchmark.class.getName(),
                    "--child", name, limited ? "1" : "3", out.toString()));
            if (saveReference) command.add("save");
            int exit = new ProcessBuilder(command).inheritIO().start().waitFor();
            if (exit != 0) throw new IllegalStateException(name + " failed with exit code " + exit);
            Timing t = Reference.JSON.readValue(Files.readString(out), Timing.class);
            System.out.printf("%8s  (%s)  %s%n", seconds(t.typical().seconds), t.range(), t.difference.same() ? "same answer" : "DIFFERENT ANSWER");
            return t;
        } finally {
            Files.delete(out);
        }
    }

    private static void child(String name, int leastRuns, Path out, boolean saveReference) throws IOException {
        FormulaDocument doc = FormulaFormat.read(Files.readString(FOLDER.resolve("formulas").resolve(name + ".json")));
        Physics physics = new Physics();
        List<Run> runs = new ArrayList<>();
        SolveLog log = null;
        Report report = null;
        double spent = 0;
        while (runs.isEmpty() || !saveReference && (runs.size() < leastRuns || spent < ENOUGH_SECONDS && runs.size() < MOST_RUNS)) {
            log = new SolveLog();
            long cpu = SYSTEM.getProcessCpuTime(), start = System.nanoTime();
            report = BoardSimulator.simulate(doc, physics, log);
            double seconds = (System.nanoTime() - start) / 1e9;
            SolveLog done = log;
            runs.add(new Run(seconds, (SYSTEM.getProcessCpuTime() - cpu) / 1e9,
                    Arrays.stream(Stage.values()).mapToDouble(done::seconds).toArray()));
            spent += seconds;
        }
        Reference answer = Reference.of(log, report);
        Path file = Reference.file(FOLDER, name);
        if (saveReference) {
            if (Files.exists(file)) {
                throw new IllegalStateException(file + " exists. Delete it first if the answers are meant to change.");
            }
            Files.writeString(file, Reference.JSON.writeValueAsString(answer) + "\n");
        }
        SolveLog last = log;
        Files.writeString(out, Reference.JSON.writeValueAsString(new Timing(name, doc.nodes().size(), log.size(),
                log.modes().size(), Arrays.stream(Stage.values()).mapToLong(last::solves).toArray(), runs,
                Reference.load(FOLDER, name).compare(answer))));
    }

    // ---------- writing it down

    private static String table(List<Timing> normal, List<Timing> limited) {
        StringBuilder s = new StringBuilder("| Formula | Nodes | Equations | Vibrations | Solves | Time | Range | Processor time |"
                + (limited.isEmpty() ? "" : " Limited Java |") + " Answer |\n|---|--:|--:|--:|--:|--:|---|--:|"
                + (limited.isEmpty() ? "" : "--:|") + "---|\n");
        for (int i = 0; i < normal.size(); i++) {
            Timing t = normal.get(i);
            boolean same = t.difference.same() && (limited.isEmpty() || limited.get(i).difference.same());
            s.append(String.format(Locale.US, "| %s | %d | %d | %d | %,d | %s | %s | %s |%s %s |%n", t.name, t.nodes, t.rows,
                    t.vibrations, Arrays.stream(t.solves).sum(), seconds(t.typical().seconds), t.range(), seconds(t.typical().cpu),
                    limited.isEmpty() ? "" : " " + seconds(limited.get(i).typical().seconds) + " |", same ? "same" : "**different**"));
        }
        return s.toString();
    }

    private static String stages(List<Timing> timings) {
        StringBuilder s = new StringBuilder();
        for (Timing t : timings) {
            s.append("| ").append(t.name).append(" stage | Time | Part of total | Solves |\n|---|--:|--:|--:|\n");
            for (Stage stage : Stage.values()) {
                double time = t.typical().stages[stage.ordinal()];
                s.append(String.format(Locale.US, "| %s | %s | %.0f%% | %,d |%n", stage.name().toLowerCase(Locale.ROOT), seconds(time),
                        100 * time / t.typical().seconds, t.solves[stage.ordinal()]));
            }
        }
        return s.toString();
    }

    private static void record(String title, String note, List<Timing> normal, List<Timing> limited, double busy) throws IOException {
        String doc = Files.readString(DOC);
        if (!doc.contains(SUMMARY_END)) {
            throw new IllegalStateException(DOC + " has lost its marker line: " + SUMMARY_END);
        }
        int number = (int) doc.lines().filter(l -> l.startsWith("## Trial ")).count();
        int main = normal.stream().map(Timing::name).toList().indexOf(MAIN);
        Timing plate = normal.get(main);
        boolean same = normal.stream().allMatch(t -> t.difference.same()) && limited.stream().allMatch(t -> t.difference.same());
        String row = String.format(Locale.US, "| %d | %s | %s | %s | %s | %,d | %s | %s |%n", number, LocalDate.now(), title,
                seconds(plate.typical().seconds), seconds(limited.get(main).typical().seconds), Arrays.stream(plate.solves).sum(),
                seconds(normal.stream().filter(t -> t != plate).mapToDouble(t -> t.typical().seconds).sum()),
                same ? "same" : "**different**");
        List<Difference> differences = new ArrayList<>();
        normal.forEach(t -> differences.add(t.difference));
        limited.forEach(t -> differences.add(t.difference));
        StringBuilder s = new StringBuilder(doc.replace(SUMMARY_END, row + SUMMARY_END).stripTrailing());
        s.append("\n\n## Trial ").append(number).append(": ").append(title).append("\n\n");
        if (note != null) s.append(note).append("\n\n");
        s.append(table(normal, limited)).append('\n').append(stages(List.of(plate))).append('\n');
        s.append(String.format(Locale.US, "Largest difference from the reference: %.1e cents in pitch, %.1e in levels, %.1e cents in pushes, %.1e in waves.%n",
                differences.stream().mapToDouble(Difference::pitchCents).max().orElse(0),
                differences.stream().mapToDouble(Difference::level).max().orElse(0),
                differences.stream().mapToDouble(Difference::pushCents).max().orElse(0),
                differences.stream().mapToDouble(Difference::wave).max().orElse(0)));
        for (int i = 0; i < normal.size(); i++) {
            for (Timing t : List.of(normal.get(i), limited.get(i))) {
                t.difference.problems().forEach(p -> s.append("\n- ").append(t.name).append(": ").append(p));
            }
        }
        s.append(String.format(Locale.US, "%nMachine: %d threads, Java %s, %.0f%% busy with other work at the start.%n",
                Runtime.getRuntime().availableProcessors(), Runtime.version().feature(), busy * 100));
        Files.writeString(DOC, s.toString());
    }

    private static String seconds(double s) {
        return s < 0.0005 ? "0 s" : String.format(Locale.US, s < 0.1 ? "%.3f s" : s < 10 ? "%.2f s" : "%.1f s", s);
    }
}
