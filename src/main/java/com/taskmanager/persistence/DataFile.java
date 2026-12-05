package com.taskmanager.persistence;

import com.taskmanager.exception.StorageException;
import com.taskmanager.util.FileStorage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads and writes the header and records of one {@code .dat} file
 * (data-model.md, Section 5).
 *
 * <p>File layout (UTF-8 text, one record per line, fields separated by
 * {@code |}):</p>
 * <pre>
 * # v1                          format version
 * # next-id: 1003               id counter, only ever increases
 * # columns: id|userId|...      column names, for people reading the file
 * T1001|U1001|Write SRS|...     records
 * </pre>
 *
 * <p>Every line starting with {@code #} is a header/comment line and blank
 * lines are ignored, so older files without the counter or the column line
 * still load. Writing always goes through {@link FileStorage#writeLines},
 * which writes a temporary file and moves it over the original atomically
 * (NFR-03).</p>
 */
final class DataFile {

    static final String VERSION_LINE = "# v1";
    private static final String NEXT_ID_PREFIX = "# next-id:";

    /**
     * One record line and its 1-based line number in the file, for error
     * messages.
     *
     * @param lineNumber line number in the file
     * @param text       the raw line
     */
    record Line(int lineNumber, String text) {
    }

    /**
     * Contents of a data file.
     *
     * @param nextId  value of the {@code # next-id:} header, or {@code 0} if
     *                the file has none (older files)
     * @param records the record lines, without header lines
     */
    record Content(long nextId, List<Line> records) {
    }

    private DataFile() {
    }

    /**
     * Reads a data file. A missing file is returned as empty content.
     *
     * @param path the file
     * @return the header counter and the record lines
     * @throws IOException      if the file cannot be read
     * @throws StorageException if the file declares an unsupported format
     *                          version or an invalid counter
     */
    static Content read(Path path) throws IOException {
        List<String> lines = FileStorage.readLines(path);
        long nextId = 0;
        List<Line> records = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (!trimmed.startsWith("#")) {
                records.add(new Line(i + 1, line));
            } else if (trimmed.startsWith("# v") && !trimmed.equals(VERSION_LINE)) {
                throw new StorageException("Unsupported format '" + trimmed + "' in " + path
                        + " (expected '" + VERSION_LINE + "')", null);
            } else if (trimmed.startsWith(NEXT_ID_PREFIX)) {
                String value = trimmed.substring(NEXT_ID_PREFIX.length()).trim();
                try {
                    nextId = Long.parseLong(value);
                } catch (NumberFormatException e) {
                    throw new StorageException("Invalid id counter '" + value + "' in " + path
                            + " (line " + (i + 1) + ")", e);
                }
            }
        }
        return new Content(nextId, records);
    }

    /**
     * Writes a data file: version line, id counter, column names, records.
     *
     * @param path    the file
     * @param nextId  the id counter to store
     * @param columns column names, joined with {@code |} in the header
     * @param records the record lines
     * @throws IOException if the file cannot be written
     */
    static void write(Path path, long nextId, String columns, List<String> records) throws IOException {
        List<String> lines = new ArrayList<>(records.size() + 3);
        lines.add(VERSION_LINE);
        lines.add(NEXT_ID_PREFIX + " " + nextId);
        lines.add("# columns: " + columns);
        lines.addAll(records);
        FileStorage.writeLines(path, lines);
    }

    /**
     * Prints a warning about a skipped record (data-model.md, Rule 5).
     *
     * @param path   the file
     * @param line   the record line
     * @param reason why it was skipped
     */
    static void warnSkipped(Path path, Line line, String reason) {
        System.err.println("Warning: skipped line " + line.lineNumber() + " of " + path.getFileName()
                + " (" + reason + "): " + line.text());
    }
}
