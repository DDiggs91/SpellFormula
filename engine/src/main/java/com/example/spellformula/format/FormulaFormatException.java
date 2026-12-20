package com.example.spellformula.format;

import java.util.List;

/** A formula document that is not valid JSON, breaks the schema, or cannot be simulated yet. */
public final class FormulaFormatException extends RuntimeException {

    private final String summary;
    private final List<String> problems;

    public FormulaFormatException(String summary, List<String> problems) {
        super(summary + (problems.isEmpty() ? "" : ": " + String.join("; ", problems)));
        this.summary = summary;
        this.problems = List.copyOf(problems);
    }

    public FormulaFormatException(String summary) {
        this(summary, List.of());
    }

    /** What is wrong, without the list of problems. */
    public String summary() {
        return summary;
    }

    /** Each problem found, in order. Empty when the summary says it all. */
    public List<String> problems() {
        return problems;
    }
}
