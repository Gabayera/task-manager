package com.taskmanager.presentation;

import com.taskmanager.persistence.FileCategoryRepository;
import com.taskmanager.persistence.FileTaskRepository;
import com.taskmanager.persistence.FileUserRepository;
import com.taskmanager.service.AuthService;
import com.taskmanager.service.CategoryService;
import com.taskmanager.service.ReminderService;
import com.taskmanager.service.TaskService;
import com.taskmanager.testframework.Assert;
import com.taskmanager.testframework.TestCase;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Smoke tests for {@link ConsoleUI}: the UI is driven with scripted input
 * (one answer per line) and the printed output is checked.
 */
public final class ConsoleUITest extends TestCase {

    private static final String REGISTER_AND_LOGIN =
            "2\nalice\nsecret123\nsecret123\n"   // register
            + "1\nalice\nsecret123\n";           // log in

    private Path dataDir;

    @Override
    protected void setUp() throws IOException {
        dataDir = Files.createTempDirectory("consoleui-test");
    }

    @Override
    protected void tearDown() throws IOException {
        try (Stream<Path> files = Files.walk(dataDir)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    /** Valid flow: register, log in, create a task, list it, log out, exit. */
    public void testRegisterLoginCreateAndListTask() {
        String output = run(REGISTER_AND_LOGIN
                + "2\nWrite SRS\nChapter 1-8\n\nHIGH\n\ndesign,srs\n"  // create task
                + "1\n"                                                // list tasks
                + "11\n0\n");                                          // log out, exit

        Assert.assertTrue(output.contains("Account 'alice' created"));
        Assert.assertTrue(output.contains("Welcome, alice."));
        Assert.assertTrue(output.contains(">> Task T1001 created (status TODO)."));
        Assert.assertTrue(output.contains("Write SRS"));
        Assert.assertTrue(output.contains("design,srs"));
        Assert.assertTrue(output.contains("Logged out alice."));
        Assert.assertTrue(output.contains("Goodbye."));
    }

    /** Data written in one run is visible in a new run (acceptance criterion 1). */
    public void testDataSurvivesRestart() {
        run(REGISTER_AND_LOGIN + "2\nBuy milk\n\n\n\n\n\n11\n0\n");

        String second = run("1\nalice\nsecret123\n1\n11\n0\n");

        Assert.assertTrue(second.contains("Buy milk"));
    }

    /** Error condition: bad input never crashes the program. */
    public void testInvalidInputShowsErrorsAndKeepsRunning() {
        String output = run("abc\n"                         // not a number
                + "1\nnobody\nwrongpass\n"                  // bad login
                + "2\nbob\nshort\nshort\n"                  // password too short
                + REGISTER_AND_LOGIN
                + "3\n"                                     // no tasks yet
                + "2\nFirst\n\n\n\n\n\n"                       // create one
                + "3\ndo the homework\n"                     // unknown task id
                + "2\nX\n\n2025-13-40\n\n\n\n\n"            // bad date, then valid empty
                + "11\n0\n");

        Assert.assertTrue(output.contains("Invalid input"));
        Assert.assertTrue(output.contains("Invalid credentials"));
        Assert.assertTrue(output.contains("cannot be less than 8 characters"));
        Assert.assertTrue(output.contains("You have no tasks yet"));
        Assert.assertTrue(output.contains("Task not found: 'do the homework'"));
        Assert.assertTrue(output.contains("Invalid date format"));
        Assert.assertTrue(output.contains("Goodbye."));
    }

    /** Deleting asks for confirmation; answering "n" keeps the task. */
    public void testDeleteRequiresConfirmation() {
        String output = run(REGISTER_AND_LOGIN
                + "2\nKeep me\n\n\n\n\n\n"
                + "5\nT1001\nn\n"     // refuse
                + "1\n"
                + "5\nT1001\ny\n"     // confirm
                + "11\n0\n");

        Assert.assertTrue(output.contains("Nothing deleted."));
        Assert.assertTrue(output.contains(">> Task T1001 deleted."));
    }

    /** End of input (Ctrl+D) ends the program cleanly. */
    public void testEndOfInputExitsCleanly() {
        String output = run("");

        Assert.assertTrue(output.contains("Goodbye."));
    }

    private String run(String input) {
        FileTaskRepository tasks = new FileTaskRepository(dataDir.resolve("tasks.dat"));
        FileCategoryRepository categories = new FileCategoryRepository(dataDir.resolve("categories.dat"));
        FileUserRepository users = new FileUserRepository(dataDir.resolve("users.dat"));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Terminal terminal = new LineTerminal(
                new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(out, true, StandardCharsets.UTF_8));

        new ConsoleUI(terminal, new AuthService(users), new TaskService(tasks, categories),
                new CategoryService(categories), new ReminderService(tasks)).run();

        return out.toString(StandardCharsets.UTF_8);
    }
}
