package com.taskmanager.presentation;

import java.io.ByteArrayOutputStream;
import java.io.Console;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.PushbackInputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * Interactive terminal for Linux and macOS, using only the JDK.
 *
 * <p>Java reads the console line by line, so it cannot see arrow keys. This
 * class switches the terminal into "raw" mode with the standard
 * {@code stty} command (the same technique libraries such as JLine use on
 * Unix), reads the bytes of every key press and decodes the ANSI escape
 * sequences itself. The original terminal settings are restored by
 * {@link #close()} and by a JVM shutdown hook.</p>
 *
 * <p>Features:</p>
 * <ul>
 *   <li>menus: Up/Down (or k/j), Home/End, Enter, number shortcuts, Esc = back;</li>
 *   <li>line editing: Left/Right, Home/End (Ctrl+A/Ctrl+E), Backspace, Delete,
 *       Ctrl+U (clear), Up/Down history;</li>
 *   <li>Tab completion: completes the unique match or the common prefix,
 *       a second Tab lists all matches;</li>
 *   <li>masked password input, colours, UTF-8 input (e.g. Persian text);</li>
 *   <li>Esc / Ctrl+C cancel the current input, Ctrl+D on an empty line ends
 *       the program.</li>
 * </ul>
 */
public final class RawTerminal implements Terminal {

    private static final String CSI = "\033[";
    private static final int MAX_VISIBLE_ITEMS = 12;
    private static final int MAX_LISTED_COMPLETIONS = 30;

    private enum Kind {
        CHAR, ENTER, TAB, BACKSPACE, DELETE, UP, DOWN, LEFT, RIGHT, HOME, END,
        ESC, CTRL_C, CTRL_D, CTRL_U, EOF, OTHER
    }

    private record Key(Kind kind, String text) {
        static Key of(Kind kind) {
            return new Key(kind, "");
        }
    }

    private final PushbackInputStream in;
    private final PrintStream out;
    private final String savedSttyState;
    private final List<String> history = new ArrayList<>();
    private boolean closed;

    /**
     * Creates a terminal over the given streams. Package-private so tests can
     * feed key presses without a real terminal.
     *
     * @param in             source of key bytes
     * @param out            destination of output
     * @param savedSttyState settings to restore on close, or {@code null}
     */
    RawTerminal(InputStream in, PrintStream out, String savedSttyState) {
        this.in = new PushbackInputStream(in, 1);
        this.out = out;
        this.savedSttyState = savedSttyState;
    }

    /**
     * Switches the real terminal to raw mode, if possible.
     *
     * @return the interactive terminal, or empty when stdin/stdout is not a
     *         terminal, on Windows, or when {@code stty} is not available
     */
    public static Optional<Terminal> tryCreate() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win") || !isRealTerminal()) {
            return Optional.empty();
        }
        try {
            String saved = stty("-g").trim();
            if (saved.isEmpty()) {
                return Optional.empty();
            }
            // No line buffering, no echo, Ctrl+C / Ctrl+S / Ctrl+Q read as keys.
            stty("-icanon -echo -isig -ixon min 1 time 0");
            RawTerminal terminal = new RawTerminal(System.in, System.out, saved);
            Runtime.getRuntime().addShutdownHook(new Thread(terminal::close));
            return Optional.of(terminal);
        } catch (IOException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private static boolean isRealTerminal() {
        Console console = System.console();
        if (console == null) {
            return false;
        }
        try {
            // Java 22+: System.console() may exist even when redirected.
            Method isTerminal = Console.class.getMethod("isTerminal");
            return (Boolean) isTerminal.invoke(console);
        } catch (NoSuchMethodException e) {
            return true; // Java 17-21: console() is null unless both ends are a terminal.
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static String stty(String args) throws IOException, InterruptedException {
        Process process = new ProcessBuilder("sh", "-c", "stty " + args + " < /dev/tty")
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (process.waitFor() != 0) {
            throw new IOException("stty failed: " + output.trim());
        }
        return output;
    }

    // ------------------------------------------------------------- Terminal

    @Override
    public boolean isInteractive() {
        return true;
    }

    @Override
    public void println(String text) {
        out.println(text);
        out.flush();
    }

    @Override
    public String readLine(String prompt, Completer completer) {
        return edit(prompt, completer, false).trim();
    }

    @Override
    public String readPassword(String prompt) {
        return edit(prompt, Completer.NONE, true);
    }

    @Override
    public int select(String title, List<MenuItem> items, int cancelKey, int initialKey) {
        if (items.isEmpty()) {
            throw new IllegalArgumentException("items must not be empty");
        }
        boolean canCancel = items.stream().anyMatch(i -> i.key() == cancelKey);
        int index = 0;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).key() == initialKey) {
                index = i;
            }
        }
        String typed = "";
        int top = 0;
        int chosen;

        out.print(CSI + "?25l"); // hide cursor
        int drawn = 0;
        try {
            while (true) {
                top = Math.max(Math.min(top, index), index - MAX_VISIBLE_ITEMS + 1);
                clearLines(drawn);
                drawn = drawMenu(title, items, index, top, canCancel);

                Key key = readKey();
                int n = items.size();
                switch (key.kind()) {
                    case UP -> { index = (index - 1 + n) % n; typed = ""; }
                    case DOWN, TAB -> { index = (index + 1) % n; typed = ""; }
                    case HOME -> { index = 0; typed = ""; }
                    case END -> { index = n - 1; typed = ""; }
                    case BACKSPACE -> typed = "";
                    case ENTER -> {
                        chosen = items.get(index).key();
                        return finishSelect(drawn, title, items, chosen);
                    }
                    case ESC, CTRL_C -> {
                        if (canCancel) {
                            return finishSelect(drawn, title, items, cancelKey);
                        }
                    }
                    case CTRL_D, EOF -> throw new NoSuchElementException("end of input");
                    case CHAR -> {
                        String c = key.text();
                        if (c.equals("k")) {
                            index = (index - 1 + n) % n;
                        } else if (c.equals("j")) {
                            index = (index + 1) % n;
                        } else if (c.equals("q") && canCancel) {
                            return finishSelect(drawn, title, items, cancelKey);
                        } else if (c.length() == 1 && Character.isDigit(c.charAt(0))) {
                            typed = matchesAny(items, typed + c) ? typed + c
                                    : matchesAny(items, c) ? c : "";
                            if (typed.isEmpty()) {
                                bell();
                                continue;
                            }
                            int exact = indexOfKey(items, typed);
                            if (exact >= 0) {
                                index = exact;
                                if (countPrefix(items, typed) == 1) {
                                    return finishSelect(drawn, title, items, items.get(exact).key());
                                }
                            } else {
                                index = firstWithPrefix(items, typed);
                            }
                        }
                    }
                    default -> { }
                }
            }
        } finally {
            out.print(CSI + "?25h"); // show cursor
            out.flush();
        }
    }

    @Override
    public String style(String text, Style style) {
        String code = switch (style) {
            case BOLD -> "1";
            case DIM -> "2";
            case RED -> "31";
            case GREEN -> "32";
            case YELLOW -> "33";
            case CYAN -> "36";
        };
        return CSI + code + "m" + text + CSI + "0m";
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        out.print(CSI + "?25h");
        out.flush();
        if (savedSttyState != null) {
            try {
                stty(savedSttyState);
            } catch (IOException e) {
                System.err.println("Could not restore terminal settings; run 'stty sane'.");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    // ---------------------------------------------------------- line editor

    private String edit(String prompt, Completer completer, boolean mask) {
        StringBuilder buffer = new StringBuilder();
        int cursor = 0;
        int historyIndex = history.size();
        String draft = "";
        boolean lastWasTab = false;

        render(prompt, buffer, cursor, mask);
        while (true) {
            Key key = readKey();
            boolean isTab = false;
            switch (key.kind()) {
                case ENTER -> {
                    out.println();
                    out.flush();
                    String line = buffer.toString();
                    if (!mask && !line.isBlank()
                            && (history.isEmpty() || !history.get(history.size() - 1).equals(line))) {
                        history.add(line);
                    }
                    return line;
                }
                case CHAR -> {
                    buffer.insert(cursor, key.text());
                    cursor += key.text().length();
                }
                case BACKSPACE -> {
                    if (cursor > 0) {
                        buffer.deleteCharAt(--cursor);
                    }
                }
                case DELETE -> {
                    if (cursor < buffer.length()) {
                        buffer.deleteCharAt(cursor);
                    }
                }
                case LEFT -> cursor = Math.max(0, cursor - 1);
                case RIGHT -> cursor = Math.min(buffer.length(), cursor + 1);
                case HOME -> cursor = 0;
                case END -> cursor = buffer.length();
                case CTRL_U -> {
                    buffer.delete(0, cursor);
                    cursor = 0;
                }
                case UP -> {
                    if (!mask && historyIndex > 0) {
                        if (historyIndex == history.size()) {
                            draft = buffer.toString();
                        }
                        historyIndex--;
                        buffer.setLength(0);
                        buffer.append(history.get(historyIndex));
                        cursor = buffer.length();
                    }
                }
                case DOWN -> {
                    if (!mask && historyIndex < history.size()) {
                        historyIndex++;
                        buffer.setLength(0);
                        buffer.append(historyIndex == history.size() ? draft : history.get(historyIndex));
                        cursor = buffer.length();
                    }
                }
                case TAB -> {
                    isTab = true;
                    if (!mask) {
                        cursor = complete(buffer, completer, lastWasTab);
                    }
                }
                case ESC, CTRL_C -> {
                    out.println();
                    out.flush();
                    throw new InputCancelledException();
                }
                case CTRL_D -> {
                    if (buffer.length() == 0) {
                        out.println();
                        out.flush();
                        throw new NoSuchElementException("end of input");
                    }
                    if (cursor < buffer.length()) {
                        buffer.deleteCharAt(cursor);
                    }
                }
                case EOF -> throw new NoSuchElementException("end of input");
                default -> { }
            }
            lastWasTab = isTab;
            render(prompt, buffer, cursor, mask);
        }
    }

    private void render(String prompt, StringBuilder buffer, int cursor, boolean mask) {
        String shown = mask ? "*".repeat(buffer.length()) : buffer.toString();
        out.print("\r" + prompt + shown + CSI + "K");
        int back = buffer.length() - cursor;
        if (back > 0) {
            out.print(CSI + back + "D");
        }
        out.flush();
    }

    /**
     * Completes the text after the last comma.
     *
     * @return the new cursor position (end of the buffer)
     */
    private int complete(StringBuilder buffer, Completer completer, boolean listAll) {
        int start = buffer.lastIndexOf(",") + 1;
        String before = buffer.substring(0, start);
        String rawToken = buffer.substring(start);
        String leading = rawToken.substring(0, rawToken.length() - rawToken.stripLeading().length());
        String token = rawToken.stripLeading();
        String lower = token.toLowerCase(Locale.ROOT);

        List<Completer.Candidate> matches = new ArrayList<>();
        for (Completer.Candidate c : completer.candidates()) {
            if (c.value().toLowerCase(Locale.ROOT).startsWith(lower)) {
                matches.add(c);
            }
        }

        if (matches.isEmpty()) {
            bell();
        } else if (matches.size() == 1) {
            buffer.setLength(0);
            buffer.append(before).append(leading).append(matches.get(0).value());
        } else {
            String common = commonPrefix(matches);
            if (common.length() > token.length()) {
                buffer.setLength(0);
                buffer.append(before).append(leading).append(common);
            } else if (listAll || token.isEmpty()) {
                listCandidates(matches);
            } else {
                bell();
            }
        }
        return buffer.length();
    }

    private void listCandidates(List<Completer.Candidate> matches) {
        out.println();
        int width = matches.stream().mapToInt(c -> c.value().length()).max().orElse(0);
        int shown = 0;
        for (Completer.Candidate c : matches) {
            if (shown++ == MAX_LISTED_COMPLETIONS) {
                out.println(style("  ... " + (matches.size() - MAX_LISTED_COMPLETIONS) + " more", Style.DIM));
                break;
            }
            String padded = String.format("%-" + width + "s", c.value());
            out.println("  " + style(padded, Style.CYAN)
                    + (c.description().isEmpty() ? "" : "  " + style(c.description(), Style.DIM)));
        }
    }

    private static String commonPrefix(List<Completer.Candidate> matches) {
        String first = matches.get(0).value();
        int length = first.length();
        for (Completer.Candidate c : matches) {
            String other = c.value();
            int i = 0;
            while (i < length && i < other.length()
                    && Character.toLowerCase(first.charAt(i)) == Character.toLowerCase(other.charAt(i))) {
                i++;
            }
            length = i;
        }
        return first.substring(0, length);
    }

    // ---------------------------------------------------------------- menus

    private int drawMenu(String title, List<MenuItem> items, int index, int top, boolean canCancel) {
        int lines = 0;
        if (title != null) {
            out.println(style(title, Style.BOLD));
            lines++;
        }
        int end = Math.min(items.size(), top + MAX_VISIBLE_ITEMS);
        if (top > 0) {
            out.println(style("   ↑ " + top + " more", Style.DIM));
            lines++;
        }
        for (int i = top; i < end; i++) {
            MenuItem item = items.get(i);
            String text = String.format("%2d) %s", item.key(), item.label());
            if (i == index) {
                out.println(style("❯ ", Style.CYAN) + CSI + "7m" + text + CSI + "0m");
            } else {
                out.println("  " + text);
            }
            lines++;
        }
        if (end < items.size()) {
            out.println(style("   ↓ " + (items.size() - end) + " more", Style.DIM));
            lines++;
        }
        out.println(style("↑/↓ move · Enter select · number = shortcut"
                + (canCancel ? " · Esc back" : ""), Style.DIM));
        out.flush();
        return lines + 1;
    }

    /** Collapses the menu into one line, e.g. "Priority > HIGH". */
    private int finishSelect(int drawn, String title, List<MenuItem> items, int chosen) {
        clearLines(drawn);
        String label = items.stream().filter(i -> i.key() == chosen)
                .map(MenuItem::label).findFirst().orElse("");
        out.println((title == null ? "" : title + " ") + style("> ", Style.CYAN) + label);
        out.flush();
        return chosen;
    }

    private void clearLines(int count) {
        if (count > 0) {
            out.print(CSI + count + "A\r" + CSI + "J");
        }
    }

    private static boolean matchesAny(List<MenuItem> items, String prefix) {
        return countPrefix(items, prefix) > 0;
    }

    private static int countPrefix(List<MenuItem> items, String prefix) {
        int count = 0;
        for (MenuItem item : items) {
            if (String.valueOf(item.key()).startsWith(prefix)) {
                count++;
            }
        }
        return count;
    }

    private static int firstWithPrefix(List<MenuItem> items, String prefix) {
        for (int i = 0; i < items.size(); i++) {
            if (String.valueOf(items.get(i).key()).startsWith(prefix)) {
                return i;
            }
        }
        return 0;
    }

    private static int indexOfKey(List<MenuItem> items, String typed) {
        for (int i = 0; i < items.size(); i++) {
            if (String.valueOf(items.get(i).key()).equals(typed)) {
                return i;
            }
        }
        return -1;
    }

    private void bell() {
        out.print("\007");
        out.flush();
    }

    // ------------------------------------------------------------ key input

    private Key readKey() {
        try {
            int b = in.read();
            if (b == -1) {
                return Key.of(Kind.EOF);
            }
            return switch (b) {
                case '\r', '\n' -> Key.of(Kind.ENTER);
                case '\t' -> Key.of(Kind.TAB);
                case 127, 8 -> Key.of(Kind.BACKSPACE);
                case 3 -> Key.of(Kind.CTRL_C);
                case 4 -> Key.of(Kind.CTRL_D);
                case 1 -> Key.of(Kind.HOME);   // Ctrl+A
                case 5 -> Key.of(Kind.END);    // Ctrl+E
                case 21 -> Key.of(Kind.CTRL_U);
                case 27 -> readEscapeSequence();
                default -> b < 32 ? Key.of(Kind.OTHER) : readCharacter(b);
            };
        } catch (IOException e) {
            return Key.of(Kind.EOF);
        }
    }

    /** Decodes one UTF-8 character starting with byte {@code first}. */
    private Key readCharacter(int first) throws IOException {
        if (first < 0x80) {
            return new Key(Kind.CHAR, String.valueOf((char) first));
        }
        int extra = first >= 0xF0 ? 3 : first >= 0xE0 ? 2 : 1;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(first);
        for (int i = 0; i < extra; i++) {
            int next = in.read();
            if (next == -1) {
                break;
            }
            bytes.write(next);
        }
        return new Key(Kind.CHAR, bytes.toString(StandardCharsets.UTF_8));
    }

    /** Reads what follows an ESC byte: an arrow/Home/End/Delete key or a lone Esc. */
    private Key readEscapeSequence() throws IOException {
        if (!waitForInput()) {
            return Key.of(Kind.ESC);
        }
        int b = in.read();
        if (b == 27) {
            in.unread(b); // Esc followed at once by another key: read that key next
            return Key.of(Kind.ESC);
        }
        if (b != '[' && b != 'O') {
            return Key.of(Kind.OTHER); // Alt+key: ignored
        }
        StringBuilder seq = new StringBuilder();
        int c;
        do {
            c = in.read();
            if (c == -1) {
                break;
            }
            seq.append((char) c);
        } while (c < 0x40 || c > 0x7E); // parameters until the final byte
        return switch (seq.toString()) {
            case "A" -> Key.of(Kind.UP);
            case "B" -> Key.of(Kind.DOWN);
            case "C" -> Key.of(Kind.RIGHT);
            case "D" -> Key.of(Kind.LEFT);
            case "H", "1~", "7~" -> Key.of(Kind.HOME);
            case "F", "4~", "8~" -> Key.of(Kind.END);
            case "3~" -> Key.of(Kind.DELETE);
            default -> Key.of(Kind.OTHER);
        };
    }

    /** A lone Esc is not followed by more bytes within a few milliseconds. */
    private boolean waitForInput() throws IOException {
        if (in.available() > 0) {
            return true;
        }
        try {
            Thread.sleep(30);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return in.available() > 0;
    }
}
