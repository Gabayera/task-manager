package com.taskmanager.presentation;

import com.taskmanager.presentation.Terminal.MenuItem;
import com.taskmanager.testframework.Assert;
import com.taskmanager.testframework.TestCase;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Tests for {@link RawTerminal}: key presses are fed as the bytes a real
 * terminal sends (for example {@code ESC [ A} for the Up arrow).
 */
public final class RawTerminalTest extends TestCase {

    private static final String UP = "\033[A";
    private static final String DOWN = "\033[B";
    private static final String LEFT = "\033[D";
    private static final String ENTER = "\r";
    private static final String TAB = "\t";
    private static final String ESC = "\033";
    private static final String CTRL_C = "\003";
    private static final String CTRL_D = "\004";
    private static final String BACKSPACE = "\177";

    private static final List<MenuItem> MENU = List.of(
            new MenuItem(1, "One"), new MenuItem(2, "Two"), new MenuItem(10, "Ten"),
            new MenuItem(11, "Eleven"), new MenuItem(0, "Back"));

    private ByteArrayOutputStream output;

    private RawTerminal terminal(String keys) {
        output = new ByteArrayOutputStream();
        return new RawTerminal(new ByteArrayInputStream(keys.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(output, true, StandardCharsets.UTF_8), null);
    }

    // -------------------------------------------------------------- menus

    public void testArrowKeysMoveTheSelection() {
        Assert.assertEquals(10, terminal(DOWN + DOWN + ENTER).select(null, MENU, 0));
        Assert.assertEquals(0, terminal(UP + ENTER).select(null, MENU, 0)); // wraps around
        Assert.assertEquals(2, terminal(DOWN + DOWN + UP + ENTER).select(null, MENU, 0));
    }

    public void testNumberShortcuts() {
        Assert.assertEquals(2, terminal("2").select(null, MENU, 0));           // unique: chosen at once
        Assert.assertEquals(11, terminal("11").select(null, MENU, 0));         // two digits
        Assert.assertEquals(1, terminal("1" + ENTER).select(null, MENU, 0));   // "1" waits for 10/11
    }

    public void testEscapeReturnsCancelKey() {
        Assert.assertEquals(0, terminal(DOWN + ESC).select(null, MENU, 0));
    }

    public void testEscapeIsIgnoredWithoutCancelKey() {
        Assert.assertEquals(2, terminal(ESC + DOWN + ENTER).select(null, MENU, -1));
    }

    public void testInitialKeyIsHighlighted() {
        Assert.assertEquals(11, terminal(ENTER).select(null, MENU, 0, 11));
    }

    // ------------------------------------------------------- line editing

    public void testCursorMovementAndInsert() {
        Assert.assertEquals("abc", terminal("ac" + LEFT + "b" + ENTER).readLine("> "));
    }

    public void testBackspace() {
        Assert.assertEquals("ab", terminal("abx" + BACKSPACE + ENTER).readLine("> "));
    }

    public void testHistoryWithUpArrow() {
        RawTerminal t = terminal("first" + ENTER + "second" + ENTER + UP + UP + ENTER);
        t.readLine("> ");
        t.readLine("> ");
        Assert.assertEquals("first", t.readLine("> "));
    }

    public void testUtf8Input() {
        Assert.assertEquals("سلام", terminal("سلام" + ENTER).readLine("> "));
    }

    public void testPasswordIsMaskedAndNotInHistory() {
        RawTerminal t = terminal("secret123" + ENTER + UP + ENTER);
        Assert.assertEquals("secret123", t.readPassword("Password: "));
        Assert.assertFalse(output.toString(StandardCharsets.UTF_8).contains("secret"));
        Assert.assertEquals("", t.readLine("> "));
    }

    // --------------------------------------------------------- completion

    public void testTabCompletesUniqueMatch() {
        Completer ids = Completer.of(List.of("T1001", "T1002", "T2001"));
        Assert.assertEquals("T2001", terminal("t2" + TAB + ENTER).readLine("> ", ids));
    }

    public void testTabCompletesCommonPrefixThenLists() {
        Completer ids = Completer.of(List.of("T1001", "T1002"));
        RawTerminal t = terminal("T" + TAB + TAB + TAB + "2" + ENTER);
        Assert.assertEquals("T1002", t.readLine("> ", ids));
        Assert.assertTrue(output.toString(StandardCharsets.UTF_8).contains("T1001"));
    }

    public void testTabCompletesLastItemOfCommaList() {
        Completer tags = Completer.of(List.of("design", "srs"));
        Assert.assertEquals("design, srs", terminal("design, s" + TAB + ENTER).readLine("> ", tags));
    }

    // ------------------------------------------------- cancel / end input

    public void testCtrlCCancelsInput() {
        Assert.assertThrows(InputCancelledException.class, () -> terminal("abc" + CTRL_C).readLine("> "));
    }

    public void testCtrlDOnEmptyLineEndsInput() {
        Assert.assertThrows(NoSuchElementException.class, () -> terminal(CTRL_D).readLine("> "));
        Assert.assertThrows(NoSuchElementException.class, () -> terminal("").select(null, MENU, 0));
    }
}
