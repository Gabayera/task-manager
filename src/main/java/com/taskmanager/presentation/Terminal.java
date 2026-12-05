package com.taskmanager.presentation;

import java.util.List;

/**
 * Abstraction of the text terminal used by {@link ConsoleUI}.
 *
 * <p>Two implementations exist:</p>
 * <ul>
 *   <li>{@link RawTerminal}: interactive mode for a real Unix terminal
 *       (arrow-key menus, line editing, history, Tab completion, masked
 *       passwords, colours);</li>
 *   <li>{@link LineTerminal}: plain line-by-line mode, used on Windows, in
 *       IDE consoles, with piped input and in tests.</li>
 * </ul>
 *
 * <p>Reading methods throw {@link InputCancelledException} when the user
 * cancels (Esc / Ctrl+C) and {@link java.util.NoSuchElementException} when
 * the input ends (Ctrl+D or end of a piped file).</p>
 */
public interface Terminal {

    /** Text styles; {@link LineTerminal} ignores them. */
    enum Style { BOLD, DIM, RED, GREEN, YELLOW, CYAN }

    /** One selectable entry of a menu: the number shortcut and its label. */
    record MenuItem(int key, String label) {
    }

    /**
     * Tells whether arrow-key menus and pickers are available.
     *
     * @return {@code true} for {@link RawTerminal}
     */
    boolean isInteractive();

    /**
     * Prints one line.
     *
     * @param text the text to print
     */
    void println(String text);

    /**
     * Reads one line of text, trimmed.
     *
     * @param prompt    text shown before the cursor
     * @param completer values offered by the Tab key (ignored in plain mode)
     * @return the entered text, never {@code null} (may be empty)
     */
    String readLine(String prompt, Completer completer);

    /**
     * Reads one line without completion.
     *
     * @param prompt text shown before the cursor
     * @return the entered text, trimmed
     */
    default String readLine(String prompt) {
        return readLine(prompt, Completer.NONE);
    }

    /**
     * Reads a password; the interactive terminal shows {@code *} instead of
     * the characters and does not store it in the history.
     *
     * @param prompt text shown before the cursor
     * @return the entered password (not trimmed)
     */
    String readPassword(String prompt);

    /**
     * Lets the user choose one item of a menu.
     *
     * @param title      heading printed above the items, or {@code null}
     * @param items      the items; their keys must be distinct
     * @param cancelKey  key returned when the user presses Esc, or a key
     *                   not in {@code items} to ignore Esc
     * @param initialKey key of the item highlighted first
     * @return the key of the chosen item
     */
    int select(String title, List<MenuItem> items, int cancelKey, int initialKey);

    /**
     * Same as {@link #select(String, List, int, int)} with the first item
     * highlighted.
     *
     * @param title     heading, or {@code null}
     * @param items     the items
     * @param cancelKey key returned on Esc
     * @return the key of the chosen item
     */
    default int select(String title, List<MenuItem> items, int cancelKey) {
        return select(title, items, cancelKey, items.get(0).key());
    }

    /**
     * Applies a style to a text.
     *
     * @param text  the text
     * @param style the style
     * @return the styled text, or {@code text} unchanged in plain mode
     */
    String style(String text, Style style);

    /** Restores the terminal to its original state. Safe to call twice. */
    void close();
}
