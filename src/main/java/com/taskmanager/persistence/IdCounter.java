package com.taskmanager.persistence;

import java.util.Collection;

/**
 * Generates ids such as {@code T1001}, {@code T1002}, ... for one data file.
 *
 * <p>The counter only increases and is stored in the file header
 * ({@code # next-id:}), so an id is never reused, not even after the record
 * with the highest id was deleted and the program restarted (Rule 6.3.4).
 * It is never lower than the highest stored id + 1, so files written before
 * the counter existed, or edited by hand, are handled safely.</p>
 */
final class IdCounter {

    /** Number of the first id ever handed out: {@code prefix + 1001}. */
    static final long FIRST = 1001;

    private final String prefix;
    private long next;

    /**
     * Creates a counter.
     *
     * @param prefix      id prefix letter, e.g. {@code "T"}
     * @param stored      counter read from the file header, or {@code 0}
     * @param existingIds ids of the records already in the file
     */
    IdCounter(String prefix, long stored, Collection<String> existingIds) {
        this.prefix = prefix;
        long highest = FIRST - 1;
        for (String id : existingIds) {
            highest = Math.max(highest, numberOf(id));
        }
        this.next = Math.max(stored, highest + 1);
    }

    /**
     * Returns a new id and advances the counter.
     *
     * @return the new id
     */
    String next() {
        return prefix + next++;
    }

    /**
     * Returns the value to store in the file header.
     *
     * @return the number of the next id that will be handed out
     */
    long peek() {
        return next;
    }

    /** Numeric part of an id, or 0 if it has none. */
    private static long numberOf(String id) {
        if (id == null || id.length() < 2) {
            return 0;
        }
        try {
            return Long.parseLong(id.substring(1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
