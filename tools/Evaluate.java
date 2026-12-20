// Prints the Evaluator's grades for formula files that have an intent, one row per circuit.
// Run from the repo root after mvn compile:
//   mvn -q -pl engine dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt
//   java -cp engine/target/classes:$(cat /tmp/cp.txt) tools/Evaluate.java ui/src/static/examples/compare-*.json
// Files without an intent are skipped. Add -v to list each note and every measure's detail.
import com.example.spellformula.engine.Physics;
import com.example.spellformula.format.Evaluator;
import com.example.spellformula.format.Evaluator.CircuitEvaluation;
import com.example.spellformula.format.Evaluator.Measure;
import com.example.spellformula.format.FormulaDocument;
import com.example.spellformula.format.FormulaFormat;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Evaluate {
    static final String[] GRADED = {Evaluator.ACCURACY, Evaluator.LOUDNESS, Evaluator.BALANCE, Evaluator.MARGIN,
            Evaluator.UNWANTED};

    public static void main(String[] args) throws Exception {
        boolean verbose = List.of(args).contains("-v");
        Physics physics = Physics.load(Path.of("config/physics.properties"));
        System.out.printf("%-34s %-16s %-22s %8s %8s %8s %8s %8s  %s%n", "board", "circuit", "intent",
                "accuracy", "loud", "balance", "margin", "unwanted", "total cents off");
        for (String a : args) {
            if (a.equals("-v")) continue;
            FormulaDocument doc = FormulaFormat.read(Files.readString(Path.of(a)));
            Evaluator.Evaluation ev = Evaluator.evaluate(doc, physics);
            if (ev == null) continue;
            for (CircuitEvaluation c : ev.circuits()) {
                List<String> cells = new ArrayList<>();
                for (String m : GRADED) cells.add(String.format("%8.3f", c.measure(m).points()));
                Measure acc = c.measure(Evaluator.ACCURACY);
                System.out.printf("%-34s %-16s %-22s %s  %s%n", Path.of(a).getFileName(), c.battery(),
                        String.join(" ", ev.intent().notes()), String.join(" ", cells),
                        acc.value() == null ? "-" : String.format("%.2f", acc.value()));
                if (verbose) {
                    c.notes().forEach(n -> System.out.println("      note " + n));
                    c.measures().forEach(m -> System.out.println("      " + m));
                }
            }
        }
    }
}
