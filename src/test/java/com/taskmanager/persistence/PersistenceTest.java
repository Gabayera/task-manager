package com.taskmanager.persistence;

import com.taskmanager.domain.Category;
import com.taskmanager.domain.Priority;
import com.taskmanager.domain.Tag;
import com.taskmanager.domain.Task;
import com.taskmanager.domain.User;
import com.taskmanager.exception.StorageException;
import com.taskmanager.service.AuthService;
import com.taskmanager.service.CategoryService;
import com.taskmanager.service.TaskService;
import com.taskmanager.testframework.Assert;
import com.taskmanager.testframework.TestCase;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Assignment 7: data persistence tests.
 *
 * <p>
 * "Restart" means creating new repository objects on the same files,
 * exactly what {@code Main} does when the program is started again.
 * </p>
 */
public final class PersistenceTest extends TestCase {

    private Path dataDir;

    @Override
    protected void setUp() throws IOException {
        dataDir = Files.createTempDirectory("persistence-test");
    }

    @Override
    protected void tearDown() throws IOException {
        try (Stream<Path> files = Files.walk(dataDir)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    private Path file(String name) {
        return dataDir.resolve(name);
    }

    // ---------------------------------------------------- survives restart

    /** Everything created in one "run" is available in the next one. */
    public void testDataSurvivesRestart() {
        // first run
        FileUserRepository users = new FileUserRepository(file("users.dat"));
        FileTaskRepository tasks = new FileTaskRepository(file("tasks.dat"));
        FileCategoryRepository categories = new FileCategoryRepository(file("categories.dat"));
        User alice = new AuthService(users).register("alice", "secret123", "secret123");
        Category uni = new CategoryService(categories).createCategory(alice.getId(), "University", "#3366cc");
        Task task = new TaskService(tasks, categories).createTask(alice.getId(), "Write SRS",
                "Chapter 1|8", LocalDate.now().plusDays(3), Priority.HIGH, uni.getId(),
                List.of(new Tag("design")));

        // second run: brand-new objects reading the same files
        AuthService auth2 = new AuthService(new FileUserRepository(file("users.dat")));
        FileCategoryRepository categories2 = new FileCategoryRepository(file("categories.dat"));
        TaskService taskService2 = new TaskService(new FileTaskRepository(file("tasks.dat")), categories2);

        Assert.assertEquals(alice.getId(), auth2.login("alice", "secret123").getId());
        Task loaded = taskService2.getTask(alice.getId(), task.getId());
        Assert.assertEquals("Write SRS", loaded.getTitle());
        Assert.assertEquals("Chapter 1|8", loaded.getDescription().orElse(null)); // '|' escaped and restored
        Assert.assertEquals(uni.getId(), loaded.getCategoryId().orElse(null));
        Assert.assertEquals(1, categories2.findAllByUserId(alice.getId()).size());
    }

    // ------------------------------------------------------- readable file

    /** The file is plain text that a person can read in any editor. */
    public void testFileIsReadableTextWithHeader() throws IOException {
        FileCategoryRepository categories = new FileCategoryRepository(file("categories.dat"));
        categories.save(new Category(categories.nextId(), "U1001", "University", "#3366cc"));

        List<String> lines = Files.readAllLines(file("categories.dat"), StandardCharsets.UTF_8);

        Assert.assertEquals(List.of(
                "# v1",
                "# next-id: 1002",
                "# columns: id|userId|name|color",
                "C1001|U1001|University|#3366cc"), lines);
    }

    // ------------------------------------------------------ id uniqueness

    /**
     * Rule 6.3.4: the id of a deleted task is not given out again, even after a
     * restart.
     */
    public void testIdsAreNeverReusedAfterDeleteAndRestart() {
        FileTaskRepository tasks = new FileTaskRepository(file("tasks.dat"));
        tasks.save(Task.create(tasks.nextId(), "U1001", "first")); // T1001
        tasks.save(Task.create(tasks.nextId(), "U1001", "second")); // T1002
        tasks.delete("T1002");

        FileTaskRepository restarted = new FileTaskRepository(file("tasks.dat"));

        Assert.assertEquals("T1003", restarted.nextId());
    }

    /**
     * Regression: user B's first task used to get T1001 too and overwrite user A's
     * task.
     */
    public void testTwoUsersDoNotOverwriteEachOther() {
        FileTaskRepository tasks = new FileTaskRepository(file("tasks.dat"));
        FileCategoryRepository categories = new FileCategoryRepository(file("categories.dat"));
        TaskService taskService = new TaskService(tasks, categories);
        CategoryService categoryService = new CategoryService(categories);

        Task a = taskService.createTask("U1001", "Alice task", null, null, Priority.LOW, null, List.of());
        Task b = taskService.createTask("U1002", "Bob task", null, null, Priority.LOW, null, List.of());
        Category ca = categoryService.createCategory("U1001", "Work", null);
        Category cb = categoryService.createCategory("U1002", "Work", null);

        Assert.assertNotEquals(a.getId(), b.getId());
        Assert.assertNotEquals(ca.getId(), cb.getId());
        FileTaskRepository reloaded = new FileTaskRepository(file("tasks.dat"));
        Assert.assertEquals(1, reloaded.findAllByUserId("U1001").size());
        Assert.assertEquals(1, reloaded.findAllByUserId("U1002").size());
        Assert.assertEquals(2, new FileCategoryRepository(file("categories.dat")).findAll().size());
    }

    /**
     * Files written before the counter existed still load, and ids continue after
     * the highest one.
     */
    public void testOldFileWithoutCounterStillLoads() throws IOException {
        Files.writeString(file("tasks.dat"), "# v1\n"
                + "T1005|U1001|Old task|||MEDIUM|TODO|||2026-11-01T10:00|\n", StandardCharsets.UTF_8);

        FileTaskRepository tasks = new FileTaskRepository(file("tasks.dat"));

        Assert.assertEquals(1, tasks.findAllByUserId("U1001").size());
        Assert.assertEquals("T1006", tasks.nextId());
    }

    /** A hand-edited counter that is too low cannot cause duplicate ids. */
    public void testCounterIsNeverBelowHighestStoredId() throws IOException {
        Files.writeString(file("users.dat"), "# v1\n# next-id: 1001\n"
                + "U1007|bob|hash|salt|2026-11-01T10:00\n", StandardCharsets.UTF_8);

        Assert.assertEquals("U1008", new FileUserRepository(file("users.dat")).nextId());
    }

    // ---------------------------------------------------- error conditions

    /** A file of an unknown format version is rejected instead of being misread. */
    public void testUnsupportedFormatVersionIsRejected() throws IOException {
        Files.writeString(file("tasks.dat"), "# v2\nsomething\n", StandardCharsets.UTF_8);

        Assert.assertThrows(StorageException.class, () -> new FileTaskRepository(file("tasks.dat")));
    }

    /** A broken counter line is reported, not silently ignored. */
    public void testInvalidCounterIsRejected() throws IOException {
        Files.writeString(file("categories.dat"), "# v1\n# next-id: abc\n", StandardCharsets.UTF_8);

        Assert.assertThrows(StorageException.class,
                () -> new FileCategoryRepository(file("categories.dat")));
    }

    /** A malformed record is skipped; the valid records around it still load. */
    public void testMalformedRecordIsSkippedOthersLoad() throws IOException {
        Files.writeString(file("categories.dat"), "# v1\n# next-id: 1003\n"
                + "C1001|U1001|Work|#111111\n"
                + "this line is broken\n"
                + "C1002|U1001|Home|#222222\n", StandardCharsets.UTF_8);

        FileCategoryRepository categories = new FileCategoryRepository(file("categories.dat"));

        Assert.assertEquals(2, categories.findAll().size());
    }

    /** Regression: delete(Category) used to do nothing. */
    public void testDeleteCategoryObjectRemovesItFromFile() {
        FileCategoryRepository categories = new FileCategoryRepository(file("categories.dat"));
        Category c = new Category(categories.nextId(), "U1001", "Temp", "#000000");
        categories.save(c);

        categories.delete(c);

        Assert.assertTrue(new FileCategoryRepository(file("categories.dat")).findAll().isEmpty());
    }
}
