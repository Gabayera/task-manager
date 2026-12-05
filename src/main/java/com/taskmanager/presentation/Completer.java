package com.taskmanager.presentation;

import java.util.Collection;
import java.util.List;

/**
 * Supplies the values the Tab key can complete in {@link Terminal#readLine}.
 *
 * <p>Matching is a case-insensitive prefix match on the text after the last
 * comma, so a comma-separated list (for example tags) is completed item by
 * item.</p>
 */
@FunctionalInterface
public interface Completer {

    /** A completer that offers nothing. */
    Completer NONE = List::of;

    /**
     * One completion value with an optional description shown in the list.
     *
     * @param value       text inserted on completion
     * @param description extra information shown next to the value, or empty
     */
    record Candidate(String value, String description) {
    }

    /**
     * Returns all candidates; the terminal filters them by the typed prefix.
     *
     * @return the candidates (computed when Tab is pressed)
     */
    List<Candidate> candidates();

    /**
     * Creates a completer for plain values without descriptions.
     *
     * @param values the values
     * @return the completer
     */
    static Completer of(Collection<String> values) {
        List<Candidate> list = values.stream().map(v -> new Candidate(v, "")).toList();
        return () -> list;
    }
}
