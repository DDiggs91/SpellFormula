package com.example.spellformula.web;

import com.example.spellformula.format.FormulaDocument;
import com.example.spellformula.format.FormulaFormat;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** Saved formulas: one JSON file per formula in the formula folder, named after the formula. */
@Service
public class FormulaStore {

    private static final Pattern SAFE_NAME = Pattern.compile("[\\p{L}\\p{N} _.()\\-]{1,80}");

    /** A saved file: its document, or why it could not be read. */
    public record Entry(String name, FormulaDocument formula, String error) {}

    private final Path dir;

    public FormulaStore(WorkbenchProperties properties) throws IOException {
        this.dir = Files.createDirectories(properties.formulaDir());
    }

    public synchronized List<Entry> list() throws IOException {
        List<Entry> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                String name = file.getFileName().toString().replaceFirst("\\.json$", "");
                try {
                    out.add(new Entry(name, FormulaFormat.read(Files.readString(file)), null));
                } catch (RuntimeException e) {
                    out.add(new Entry(name, null, e.getMessage()));
                }
            }
        }
        return out;
    }

    public synchronized void save(String name, FormulaDocument doc) throws IOException {
        Files.writeString(fileFor(name), FormulaFormat.write(doc.withName(name)));
    }

    public synchronized void delete(String name) throws IOException {
        Files.deleteIfExists(fileFor(name));
    }

    private Path fileFor(String name) {
        if (name == null || !SAFE_NAME.matcher(name).matches() || name.startsWith(".")) {
            throw new IllegalArgumentException("Names may use letters, digits, spaces and _ . ( ) -");
        }
        return dir.resolve(name + ".json");
    }
}
