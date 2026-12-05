package com.taskmanager.presentation;

import com.taskmanager.util.ConsoleIO;

import java.io.InputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Plain line-by-line terminal built on {@link ConsoleIO}.
 *
 * <p>Used when no interactive terminal is available (Windows, IDE run
 * windows, piped input) and in tests. Menus are printed as numbered lists
 * and the user types the number.</p>
 */
public final class LineTerminal implements Terminal {

    private final ConsoleIO io;

    /**
     * Creates a plain terminal.
     *
     * @param in  input stream (usually {@code System.in})
     * @param out output stream (usually {@code System.out})
     */
    public LineTerminal(InputStream in, PrintStream out) {
        this.io = new ConsoleIO(in, out);
    }

    @Override
    public boolean isInteractive() {
        return false;
    }

    @Override
    public void println(String text) {
        io.print(text);
    }

    @Override
    public String readLine(String prompt, Completer completer) {
        return io.readString(prompt);
    }

    @Override
    public String readPassword(String prompt) {
        return io.readString(prompt);
    }

    @Override
    public int select(String title, List<MenuItem> items, int cancelKey, int initialKey) {
        if (title != null) {
            io.print(title);
        }
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (MenuItem item : items) {
            io.print(String.format("%2d) %s", item.key(), item.label()));
            min = Math.min(min, item.key());
            max = Math.max(max, item.key());
        }
        while (true) {
            int choice = io.readInt("> ", min, max);
            for (MenuItem item : items) {
                if (item.key() == choice) {
                    return choice;
                }
            }
            io.printError("Please choose one of: " + items.stream()
                    .map(i -> String.valueOf(i.key())).collect(Collectors.joining(", ")));
        }
    }

    @Override
    public String style(String text, Style style) {
        return text;
    }

    @Override
    public void close() {
        // Nothing to restore.
    }
}
