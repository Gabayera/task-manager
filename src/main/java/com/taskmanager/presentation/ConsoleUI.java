package com.taskmanager.presentation;

import com.taskmanager.domain.Category;
import com.taskmanager.domain.Priority;
import com.taskmanager.domain.Status;
import com.taskmanager.domain.Tag;
import com.taskmanager.domain.Task;
import com.taskmanager.domain.User;
import com.taskmanager.exception.AuthenticationException;
import com.taskmanager.exception.StorageException;
import com.taskmanager.exception.ValidationException;
import com.taskmanager.service.AuthService;
import com.taskmanager.service.CategoryService;
import com.taskmanager.service.ReminderService;
import com.taskmanager.service.TaskService;
import com.taskmanager.util.ConsoleIO;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Text-menu user interface of the Task Manager (presentation layer).
 *
 * <p>This class only reads input, calls the services and prints results.
 * It contains no business rules: validation happens in the service and
 * domain layers, and every {@link RuntimeException} they throw is turned
 * into a readable message by {@link #handleError(RuntimeException)}, so the
 * program never terminates because of bad input (NFR-07).</p>
 *
 * <p>Menu options whose service is not implemented yet print a
 * "not implemented yet" notice and return to the menu.</p>
 */
public class ConsoleUI {

    private static final String LINE = "-".repeat(78);

    private final ConsoleIO io;
    private final AuthService authService;
    private final TaskService taskService;
    private final CategoryService categoryService;
    private final ReminderService reminderService;

    private boolean running = true;

    /**
     * Creates the UI.
     *
     * @param io              console input/output helper
     * @param authService     registration, login, session
     * @param taskService     task operations
     * @param categoryService category operations
     * @param reminderService due-date reminders
     */
    public ConsoleUI(ConsoleIO io, AuthService authService, TaskService taskService,
                     CategoryService categoryService, ReminderService reminderService) {
        this.io = Objects.requireNonNull(io, "io");
        this.authService = Objects.requireNonNull(authService, "authService");
        this.taskService = Objects.requireNonNull(taskService, "taskService");
        this.categoryService = Objects.requireNonNull(categoryService, "categoryService");
        this.reminderService = Objects.requireNonNull(reminderService, "reminderService");
    }

    /**
     * Runs the UI until the user chooses Exit or the input ends.
     */
    public void run() {
        io.print("");
        io.print("==============================");
        io.print("        TASK MANAGER");
        io.print("==============================");
        try {
            while (running) {
                if (authService.isLoggedIn()) {
                    mainMenu();
                } else {
                    startMenu();
                }
            }
        } catch (NoSuchElementException endOfInput) {
            // Ctrl+D / Ctrl+Z or end of a piped input file.
            io.print("");
            io.print("Input closed.");
        }
        io.print("Goodbye.");
    }

    // ------------------------------------------------------------------ menus

    private void startMenu() {
        io.print("");
        io.print(" 1) Log in");
        io.print(" 2) Register");
        io.print(" 0) Exit");
        int choice = io.readInt("> ", 0, 2);
        switch (choice) {
            case 1 -> safely(this::login);
            case 2 -> safely(this::register);
            default -> running = false;
        }
    }

    private void mainMenu() {
        User user = currentUser();
        int due = reminderService.getReminders(user.getId()).size();

        io.print("");
        io.print("TASK MANAGER - " + user.getUsername()
                + " (" + due + (due == 1 ? " task" : " tasks") + " due)");
        io.print("");
        io.print(" 1) List tasks          6) Search / filter");
        io.print(" 2) Create task         7) Categories");
        io.print(" 3) Show task           8) Tags");
        io.print(" 4) Update task         9) Statistics");
        io.print(" 5) Delete task        10) Reminders");
        io.print("                       11) Log out");
        io.print("                        0) Help");
        io.print("");
        int choice = io.readInt("> ", 0, 11);

        switch (choice) {
            case 1 -> safely(this::listTasks);
            case 2 -> safely(this::createTask);
            case 3 -> safely(this::showTask);
            case 4 -> safely(this::updateTaskMenu);
            case 5 -> safely(this::deleteTask);
            case 6 -> notImplemented("Search / filter / sort",
                    "TaskService.search(userId, TaskFilter, TaskSort)  [FR-09..FR-11]");
            case 7 -> safely(this::categoriesMenu);
            case 8 -> safely(this::tagsMenu);
            case 9 -> notImplemented("Statistics",
                    "ReportService.countByStatus / overdue / completionRate  [FR-15]");
            case 10 -> safely(() -> showReminders(true));
            case 11 -> logout();
            default -> showHelp();
        }
    }

    // ------------------------------------------------------------ account

    private void register() {
        io.print("");
        io.print("-- Register --");
        String username = io.readString("Username: ");
        String password = io.readString("Password (min. 8 characters): ");
        String confirm = io.readString("Repeat password: ");
        User user = authService.register(username, password, confirm);
        success("Account '" + user.getUsername() + "' created. You can now log in.");
    }

    private void login() {
        io.print("");
        io.print("-- Log in --");
        String username = io.readString("Username: ");
        String password = io.readString("Password: ");
        User user = authService.login(username, password);
        success("Welcome, " + user.getUsername() + ".");
        showReminders(false);
    }

    private void logout() {
        String name = currentUser().getUsername();
        authService.logout();
        success("Logged out " + name + ".");
    }

    // -------------------------------------------------------------- tasks

    private void listTasks() {
        List<Task> tasks = new ArrayList<>(taskService.getTasks(userId()));
        tasks.sort(Comparator.comparing(Task::getId));
        if (tasks.isEmpty()) {
            io.print("You have no tasks yet. Choose 2 to create one.");
            return;
        }
        printTable(tasks);
    }

    private void createTask() {
        io.print("");
        io.print("-- Create task --");
        while (true) {
            String title = io.readString("Title: ");
            String description = io.readOptionalString("Description (empty = none): ");
            LocalDate dueDate = io.readDate("Due date (YYYY-MM-DD, empty = none): ");
            Priority priority = readPriority("Priority (LOW/MEDIUM/HIGH/URGENT, empty = MEDIUM): ",
                    Priority.MEDIUM);
            String categoryId = readCategoryId("Category (empty = none): ", null);
            List<Tag> tags = readTags("Tags (comma separated, empty = none): ", List.of());

            try {
                Task task = taskService.createTask(userId(), title, description, dueDate,
                        priority, categoryId, tags);
                success("Task " + task.getId() + " created (status " + task.getStatus() + ").");
                return;
            } catch (ValidationException e) {
                // UC-03 flow 4a: show the error and let the user enter the data again.
                io.printError(e.getMessage());
                if (!confirm("Enter the task again?")) {
                    return;
                }
            }
        }
    }

    private void showTask() {
        Task task = readOwnTask();
        Map<String, String> categoryNames = categoryNames();

        io.print(LINE);
        io.print(String.format("%-13s %s", "Id:", task.getId()));
        io.print(String.format("%-13s %s", "Title:", task.getTitle()));
        io.print(String.format("%-13s %s", "Description:", task.getDescription().orElse("-")));
        io.print(String.format("%-13s %s%s", "Due date:",
                task.getDueDate().map(LocalDate::toString).orElse("-"),
                isOverdue(task) ? "  (! overdue)" : ""));
        io.print(String.format("%-13s %s", "Priority:", task.getPriority()));
        io.print(String.format("%-13s %s", "Status:", task.getStatus()));
        io.print(String.format("%-13s %s", "Category:",
                task.getCategoryId().map(id -> categoryNames.getOrDefault(id, id)).orElse("-")));
        io.print(String.format("%-13s %s", "Tags:", formatTags(task.getTags(), "-")));
        io.print(String.format("%-13s %s", "Created:", task.getCreatedAt().withNano(0)));
        io.print(String.format("%-13s %s", "Completed:",
                task.getCompletedAt().map(t -> t.withNano(0).toString()).orElse("-")));
        io.print(LINE);
    }

    private void updateTaskMenu() {
        Task task = readOwnTask();
        io.print("");
        io.print("-- Update " + task.getId() + " \"" + task.getTitle() + "\" (" + task.getStatus() + ") --");
        io.print(" 1) Edit details (title, description, due date, priority, category, tags)");
        io.print(" 2) Change status");
        io.print(" 3) Mark as done");
        io.print(" 0) Back");
        int choice = io.readInt("> ", 0, 3);
        switch (choice) {
            case 1 -> editDetails(task);
            case 2 -> changeStatus(task);
            case 3 -> {
                Task done = taskService.markAsDone(task.getId());
                success("Task " + done.getId() + " is now " + done.getStatus() + ".");
            }
            default -> { }
        }
    }

    private void editDetails(Task task) {
        io.print("Press Enter to keep the current value, or type '-' to clear an optional field.");

        String title = io.readOptionalString("Title [" + task.getTitle() + "]: ");

        String description = task.getDescription().orElse(null);
        String descInput = io.readOptionalString("Description [" + task.getDescription().orElse("-") + "]: ");
        if (descInput != null) {
            description = descInput.equals("-") ? null : descInput;
        }

        LocalDate dueDate = readOptionalDate("Due date YYYY-MM-DD ["
                + task.getDueDate().map(LocalDate::toString).orElse("-") + "]: ",
                task.getDueDate().orElse(null));

        Priority priority = readPriority("Priority [" + task.getPriority() + "]: ", task.getPriority());

        String currentCategory = task.getCategoryId().orElse(null);
        String categoryId = readCategoryId("Category [" + (currentCategory == null ? "-"
                : categoryNames().getOrDefault(currentCategory, currentCategory)) + "]: ", currentCategory);

        List<Tag> tags = readTags("Tags [" + formatTags(task.getTags(), "-") + "]: ",
                new ArrayList<>(task.getTags()));

        Task updated = taskService.updateTask(task.getId(), title, description, dueDate,
                priority, categoryId, tags);
        success("Task " + updated.getId() + " updated.");
    }

    private void changeStatus(Task task) {
        List<String> allowed = new ArrayList<>();
        for (Status s : Status.values()) {
            if (task.getStatus().canTransitionTo(s)) {
                allowed.add(s.name());
            }
        }
        if (allowed.isEmpty()) {
            io.print("Task " + task.getId() + " is " + task.getStatus()
                    + "; its status can no longer change.");
            return;
        }
        String raw = io.readString("New status (" + String.join(", ", allowed) + "): ");
        Status target = Status.fromString(raw);
        Task updated = taskService.changeStatus(task.getId(), target);
        success("Task " + updated.getId() + " is now " + updated.getStatus() + ".");
    }

    private void deleteTask() {
        Task task = readOwnTask();
        if (!confirm("Delete task " + task.getId() + " \"" + task.getTitle() + "\"?")) {
            io.print("Nothing deleted.");
            return;
        }
        taskService.deleteTask(task.getId());
        success("Task " + task.getId() + " deleted.");
    }

    // --------------------------------------------------------- categories

    private void categoriesMenu() {
        io.print("");
        io.print("-- Categories --");
        io.print(" 1) List   2) Create   3) Rename   4) Delete   0) Back");
        int choice = io.readInt("> ", 0, 4);
        switch (choice) {
            case 1 -> listCategories();
            case 2 -> {
                String name = io.readString("Name: ");
                String color = io.readOptionalString("Color (e.g. #3366cc, empty = default): ");
                Category c = categoryService.createCategory(userId(), name, color);
                success("Category " + c.getId() + " \"" + c.getName() + "\" created.");
            }
            case 3 -> {
                Category c = readOwnCategory("Category to rename (name or id): ");
                String newName = io.readString("New name: ");
                categoryService.renameCategory(c.getId(), newName);
                success("Category " + c.getId() + " renamed to \"" + newName.trim() + "\".");
            }
            case 4 -> {
                Category c = readOwnCategory("Category to delete (name or id): ");
                if (confirm("Delete category \"" + c.getName() + "\"?")) {
                    categoryService.deleteCategory(c.getId());
                    success("Category " + c.getId() + " deleted.");
                } else {
                    io.print("Nothing deleted.");
                }
            }
            default -> { }
        }
    }

    private void listCategories() {
        List<Category> categories = categoryService.getCategories(userId());
        if (categories.isEmpty()) {
            io.print("You have no categories yet.");
            return;
        }
        io.print(String.format("%-7s %-24s %s", "ID", "NAME", "COLOR"));
        for (Category c : categories) {
            io.print(String.format("%-7s %-24s %s", c.getId(), cut(c.getName(), 24), c.getColor()));
        }
    }

    // --------------------------------------------------------------- tags

    private void tagsMenu() {
        io.print("");
        io.print("-- Tags --");
        io.print(" 1) List tags in use   2) Add tag to task   3) Remove tag from task   0) Back");
        int choice = io.readInt("> ", 0, 3);
        switch (choice) {
            case 1 -> notImplemented("List tags in use", "TaskService.listTagsInUse(userId)  [FR-13]");
            case 2, 3 -> {
                Task task = readOwnTask();
                Tag tag = new Tag(io.readString("Tag: "));
                Set<Tag> tags = new LinkedHashSet<>(task.getTags());
                boolean changed = (choice == 2) ? tags.add(tag) : tags.remove(tag);
                if (!changed) {
                    io.print("Nothing to do: task " + task.getId()
                            + (choice == 2 ? " already has" : " does not have") + " tag '" + tag.name() + "'.");
                    return;
                }
                taskService.updateTask(task.getId(), task.getTitle(), task.getDescription().orElse(null),
                        task.getDueDate().orElse(null), task.getPriority(),
                        task.getCategoryId().orElse(null), new ArrayList<>(tags));
                success("Tags of " + task.getId() + ": " + formatTags(tags, "(none)"));
            }
            default -> { }
        }
    }

    // ---------------------------------------------------------- reminders

    /**
     * Prints the reminder list (UC-06). Overdue tasks are marked with "!".
     *
     * @param onDemand {@code true} when the user chose the menu option; then an
     *                 empty list is reported. After login an empty list prints
     *                 nothing (UC-06 flow 2a).
     */
    private void showReminders(boolean onDemand) {
        List<Task> reminders = reminderService.getReminders(userId());
        if (reminders.isEmpty()) {
            if (onDemand) {
                io.print("No task is overdue or due within the next 24 hours.");
            }
            return;
        }
        io.print("");
        io.print("Reminders - overdue (!) or due within 24 hours:");
        for (Task t : reminders) {
            io.print(String.format("  %s %-7s %-32s due %s  [%s]",
                    reminderService.isOverdue(t) ? "!" : " ",
                    t.getId(), cut(t.getTitle(), 32), t.getDueDate().orElseThrow(), t.getPriority()));
        }
    }

    // --------------------------------------------------------------- help

    private void showHelp() {
        io.print("");
        io.print("HELP");
        io.print(LINE);
        io.print(" 1  List tasks       all your tasks as a table; '!' = overdue");
        io.print(" 2  Create task      only the title is required");
        io.print(" 3  Show task        all details of one task (enter its id, e.g. T1001)");
        io.print(" 4  Update task      edit details, change status, or mark as done");
        io.print("                     status flow: TODO -> IN_PROGRESS -> DONE, CANCELLED from both");
        io.print(" 5  Delete task      asks for confirmation first");
        io.print(" 6  Search / filter  by keyword, status, priority, category, due date");
        io.print(" 7  Categories       list, create, rename, delete");
        io.print(" 8  Tags             add or remove tags on a task");
        io.print(" 9  Statistics       tasks per status, overdue count, completion rate");
        io.print("10  Reminders        tasks overdue or due within 24 hours");
        io.print("11  Log out");
        io.print(LINE);
        io.print("Dates use the format YYYY-MM-DD. Priorities: LOW, MEDIUM, HIGH, URGENT.");
        io.print("When editing, press Enter to keep a value or type '-' to clear it.");
    }

    // ------------------------------------------------------------ helpers

    /** Runs one menu action and turns any error into a message (NFR-07). */
    private void safely(Runnable action) {
        try {
            action.run();
        } catch (NoSuchElementException endOfInput) {
            throw endOfInput;
        } catch (RuntimeException e) {
            handleError(e);
        }
    }

    /**
     * Converts an exception into a readable message. The program always
     * continues with the menu afterwards.
     *
     * @param e the exception thrown by a service or by input parsing
     */
    protected void handleError(RuntimeException e) {
        if (e instanceof ValidationException || e instanceof AuthenticationException) {
            io.printError(e.getMessage());
        } else if (e instanceof StorageException) {
            io.printError("could not save your data (" + e.getMessage()
                    + "). Check that the data folder is writable and try again.");
        } else {
            io.printError("unexpected problem: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " - " + e.getMessage()));
        }
    }

    private void notImplemented(String feature, String needed) {
        io.print("");
        io.print("[" + feature + "] is not implemented yet.");
        io.print("  Needed: " + needed);
    }

    private void success(String message) {
        io.print(">> " + message);
    }

    private User currentUser() {
        User user = authService.getCurrentUser();
        if (user == null) {
            throw new IllegalStateException("No user is logged in");
        }
        return user;
    }

    private String userId() {
        return currentUser().getId();
    }

    private boolean confirm(String question) {
        String answer = io.readString(question + " (y/N): ");
        return answer.equalsIgnoreCase("y") || answer.equalsIgnoreCase("yes");
    }

    /**
     * Reads a task id and returns the task if it belongs to the current user.
     *
     * <p>Temporary guard: the ownership check belongs in {@code TaskService}
     * (architecture decision D3). Once the service methods take a
     * {@code userId}, call them directly and remove this check.</p>
     */
    private Task readOwnTask() {
        String id = io.readString("Task id (e.g. T1001): ").toUpperCase();
        Task task = taskService.getTask(id);
        if (!task.getUserId().equals(userId())) {
            throw new ValidationException("Task not found: " + id);
        }
        return task;
    }

    private Category readOwnCategory(String prompt) {
        String input = io.readString(prompt);
        return findCategory(input).orElseThrow(
                () -> new ValidationException("Category not found: " + input));
    }

    private Optional<Category> findCategory(String nameOrId) {
        String key = nameOrId.trim();
        return categoryService.getCategories(userId()).stream()
                .filter(c -> c.getId().equalsIgnoreCase(key) || c.getName().equalsIgnoreCase(key))
                .findFirst();
    }

    private Map<String, String> categoryNames() {
        Map<String, String> names = new HashMap<>();
        for (Category c : categoryService.getCategories(userId())) {
            names.put(c.getId(), c.getName());
        }
        return names;
    }

    private Priority readPriority(String prompt, Priority whenEmpty) {
        while (true) {
            String raw = io.readOptionalString(prompt);
            if (raw == null) {
                return whenEmpty;
            }
            try {
                return Priority.fromString(raw);
            } catch (ValidationException e) {
                io.printError(e.getMessage());
            }
        }
    }

    /** Empty input returns {@code whenEmpty}; '-' returns null (no category). */
    private String readCategoryId(String prompt, String whenEmpty) {
        while (true) {
            String raw = io.readOptionalString(prompt);
            if (raw == null) {
                return whenEmpty;
            }
            if (raw.equals("-")) {
                return null;
            }
            Optional<Category> found = findCategory(raw);
            if (found.isPresent()) {
                return found.get().getId();
            }
            List<String> existing = categoryService.getCategories(userId()).stream()
                    .map(Category::getName).toList();
            io.printError("unknown category '" + raw + "'. Existing categories: "
                    + (existing.isEmpty() ? "(none - create one in menu 7)" : String.join(", ", existing))
                    + ". Leave empty for none.");
        }
    }

    /** Empty input returns {@code whenEmpty}; '-' returns an empty list. */
    private List<Tag> readTags(String prompt, List<Tag> whenEmpty) {
        while (true) {
            String raw = io.readOptionalString(prompt);
            if (raw == null) {
                return whenEmpty;
            }
            if (raw.equals("-")) {
                return List.of();
            }
            try {
                Set<Tag> tags = new LinkedHashSet<>();
                for (String part : raw.split(",")) {
                    if (!part.isBlank()) {
                        tags.add(new Tag(part));
                    }
                }
                return new ArrayList<>(tags);
            } catch (ValidationException e) {
                io.printError(e.getMessage());
            }
        }
    }

    /** Empty input keeps {@code current}; '-' clears the date. */
    private LocalDate readOptionalDate(String prompt, LocalDate current) {
        while (true) {
            String raw = io.readOptionalString(prompt);
            if (raw == null) {
                return current;
            }
            if (raw.equals("-")) {
                return null;
            }
            try {
                return LocalDate.parse(raw);
            } catch (DateTimeParseException e) {
                io.printError("invalid date '" + raw + "'. Expected format YYYY-MM-DD, e.g. 2026-12-31.");
            }
        }
    }

    private boolean isOverdue(Task task) {
        return !task.getStatus().isTerminal() && reminderService.isOverdue(task);
    }

    private void printTable(List<Task> tasks) {
        Map<String, String> categoryNames = categoryNames();
        String format = "%-1s %-7s %-26s %-10s %-8s %-11s %-12s %s";
        io.print(String.format(format, "", "ID", "TITLE", "DUE", "PRIORITY", "STATUS", "CATEGORY", "TAGS"));
        io.print(LINE);
        for (Task t : tasks) {
            io.print(String.format(format,
                    isOverdue(t) ? "!" : "",
                    t.getId(),
                    cut(t.getTitle(), 26),
                    t.getDueDate().map(LocalDate::toString).orElse("-"),
                    t.getPriority(),
                    t.getStatus(),
                    cut(t.getCategoryId().map(id -> categoryNames.getOrDefault(id, id)).orElse("-"), 12),
                    formatTags(t.getTags(), "-")));
        }
        io.print(LINE);
        io.print(tasks.size() + (tasks.size() == 1 ? " task" : " tasks"));
    }

    private static String formatTags(Set<Tag> tags, String whenEmpty) {
        if (tags.isEmpty()) {
            return whenEmpty;
        }
        return tags.stream().map(Tag::name).sorted().collect(Collectors.joining(","));
    }

    private static String cut(String text, int width) {
        return text.length() <= width ? text : text.substring(0, width - 1) + "~";
    }
}
