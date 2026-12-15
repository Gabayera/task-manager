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
import com.taskmanager.presentation.Terminal.MenuItem;
import com.taskmanager.presentation.Terminal.Style;
import com.taskmanager.service.AuthService;
import com.taskmanager.service.CategoryService;
import com.taskmanager.service.ReminderService;
import com.taskmanager.service.TaskService;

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
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Text-menu user interface of the Task Manager (presentation layer).
 *
 * <p>
 * This class only reads input, calls the services and prints results.
 * It contains no business rules: validation happens in the service and
 * domain layers, and every {@link RuntimeException} they throw is turned
 * into a readable message by {@link #handleError(RuntimeException)}, so the
 * program never terminates because of bad input (NFR-07).
 * </p>
 *
 * <p>
 * On an interactive {@link Terminal} tasks, categories, priorities and
 * statuses are chosen from arrow-key lists; on a plain terminal they are
 * typed (with Tab completion where available). Menu options whose service
 * is not implemented yet print a "not implemented yet" notice.
 * </p>
 */
public class ConsoleUI {

    private static final String LINE = "-".repeat(78);
    private static final int BACK = 0;

    private final Terminal term;
    private final AuthService authService;
    private final TaskService taskService;
    private final CategoryService categoryService;
    private final ReminderService reminderService;

    private boolean running = true;

    /**
     * Creates the UI.
     *
     * @param terminal        the terminal to talk to
     * @param authService     registration, login, session
     * @param taskService     task operations
     * @param categoryService category operations
     * @param reminderService due-date reminders
     */
    public ConsoleUI(Terminal terminal, AuthService authService, TaskService taskService,
            CategoryService categoryService, ReminderService reminderService) {
        this.term = Objects.requireNonNull(terminal, "terminal");
        this.authService = Objects.requireNonNull(authService, "authService");
        this.taskService = Objects.requireNonNull(taskService, "taskService");
        this.categoryService = Objects.requireNonNull(categoryService, "categoryService");
        this.reminderService = Objects.requireNonNull(reminderService, "reminderService");
    }

    /** Runs the UI until the user chooses Exit or the input ends. */
    public void run() {
        print("");
        print(term.style("==============================", Style.CYAN));
        print(term.style("        TASK MANAGER", Style.BOLD));
        print(term.style("==============================", Style.CYAN));
        if (term.isInteractive()) {
            print(term.style("Arrow keys move, Enter selects, Esc goes back, Tab completes.", Style.DIM));
        }
        try {
            while (running) {
                if (authService.isLoggedIn()) {
                    mainMenu();
                } else {
                    startMenu();
                }
            }
        } catch (NoSuchElementException endOfInput) {
            print("");
            print("Input closed.");
        }
        print("Goodbye.");
    }

    // ------------------------------------------------------------------ menus

    private void startMenu() {
        print("");
        int choice = term.select(null, List.of(
                new MenuItem(1, "Log in"),
                new MenuItem(2, "Register"),
                new MenuItem(0, "Exit")), 0);
        switch (choice) {
            case 1 -> safely(this::login);
            case 2 -> safely(this::register);
            default -> running = false;
        }
    }

    private void mainMenu() {
        User user = currentUser();
        int due = reminderService.getReminders(user.getId()).size();
        String dueText = due + (due == 1 ? " task" : " tasks") + " due";
        String header = "TASK MANAGER - " + user.getUsername() + " ("
                + (due > 0 ? term.style(dueText, Style.YELLOW) : dueText) + ")";

        print("");
        String todo = term.style("  (not implemented yet)", Style.DIM);
        int choice = term.select(header, List.of(
                new MenuItem(1, "List tasks"),
                new MenuItem(2, "Create task"),
                new MenuItem(3, "Show task"),
                new MenuItem(4, "Update task"),
                new MenuItem(5, "Delete task"),
                new MenuItem(6, "Search / filter" + todo),
                new MenuItem(7, "Categories"),
                new MenuItem(8, "Tags"),
                new MenuItem(9, "Statistics" + todo),
                new MenuItem(10, "Reminders"),
                new MenuItem(11, "Log out"),
                new MenuItem(0, "Help")), -1);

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
        print(term.style("-- Register --", Style.BOLD));
        String username = term.readLine("Username: ");
        String password = term.readPassword("Password (min. 8 characters): ");
        String confirm = term.readPassword("Repeat password: ");
        User user = authService.register(username, password, confirm);
        success("Account '" + user.getUsername() + "' created. You can now log in.");
    }

    private void login() {
        print(term.style("-- Log in --", Style.BOLD));
        String username = term.readLine("Username: ");
        String password = term.readPassword("Password: ");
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
        List<Task> tasks = ownTasks();
        if (tasks.isEmpty()) {
            print("You have no tasks yet. Choose 2 to create one.");
            return;
        }
        printTable(tasks);
    }

    private void createTask() {
        print(term.style("-- Create task --", Style.BOLD) + escHint());
        while (true) {
            String title = term.readLine("Title: ");
            String description = blankToNull(term.readLine("Description (empty = none): "));
            LocalDate dueDate = readDate("Due date (YYYY-MM-DD, empty = none): ", null, false);
            Priority priority = choosePriority(Priority.MEDIUM);
            String categoryId = chooseCategory(null, false);
            List<Tag> tags = readTags("Tags (comma separated, empty = none): ", List.of());

            try {
                Task task = taskService.createTask(userId(), title, description, dueDate,
                        priority, categoryId, tags);
                success("Task " + task.getId() + " created (status " + task.getStatus() + ").");
                return;
            } catch (ValidationException e) {
                // UC-03 flow 4a: show the error and let the user enter the data again.
                error(e.getMessage());
                if (!confirm("Enter the task again?")) {
                    return;
                }
            }
        }
    }

    private void showTask() {
        Task task = pickTask("Show which task?");
        Map<String, String> categoryNames = categoryNames();

        print(LINE);
        field("Id:", task.getId());
        field("Title:", term.style(task.getTitle(), Style.BOLD));
        field("Description:", task.getDescription().orElse("-"));
        field("Due date:", task.getDueDate().map(LocalDate::toString).orElse("-")
                + (isOverdue(task) ? term.style("  ! overdue", Style.RED) : ""));
        field("Priority:", task.getPriority().toString());
        field("Status:", task.getStatus().toString());
        field("Category:", task.getCategoryId().map(id -> categoryNames.getOrDefault(id, id)).orElse("-"));
        field("Tags:", formatTags(task.getTags(), "-"));
        field("Created:", task.getCreatedAt().withNano(0).toString());
        field("Completed:", task.getCompletedAt().map(t -> t.withNano(0).toString()).orElse("-"));
        print(LINE);
    }

    private void updateTaskMenu() {
        Task task = pickTask("Update which task?");
        print("");
        int choice = term.select("Update " + task.getId() + " \"" + task.getTitle() + "\" ("
                + task.getStatus() + ")",
                List.of(
                        new MenuItem(1, "Edit details (title, description, due date, priority, category, tags)"),
                        new MenuItem(2, "Change status"),
                        new MenuItem(3, "Mark as done"),
                        new MenuItem(BACK, "Back")),
                BACK);
        switch (choice) {
            case 1 -> editDetails(task);
            case 2 -> changeStatus(task);
            case 3 -> {
                Task done = taskService.markAsDone(userId(), task.getId());
                success("Task " + done.getId() + " is now " + done.getStatus() + ".");
            }
            default -> {
            }
        }
    }

    private void editDetails(Task task) {
        print(term.style("Press Enter to keep the current value, '-' clears an optional field.", Style.DIM)
                + escHint());

        String title = blankToNull(term.readLine("Title [" + task.getTitle() + "]: "));

        String description = task.getDescription().orElse(null);
        String descInput = term.readLine("Description [" + task.getDescription().orElse("-") + "]: ");
        if (!descInput.isEmpty()) {
            description = descInput.equals("-") ? null : descInput;
        }

        LocalDate dueDate = readDate("Due date YYYY-MM-DD ["
                + task.getDueDate().map(LocalDate::toString).orElse("-") + "]: ",
                task.getDueDate().orElse(null), true);
        Priority priority = choosePriority(task.getPriority());
        String categoryId = chooseCategory(task.getCategoryId().orElse(null), true);
        List<Tag> tags = readTags("Tags [" + formatTags(task.getTags(), "-") + "]: ",
                new ArrayList<>(task.getTags()));

        Task updated = taskService.updateTask(userId(), task.getId(), title, description, dueDate,
                priority, categoryId, tags);
        success("Task " + updated.getId() + " updated.");
    }

    private void changeStatus(Task task) {
        List<Status> allowed = new ArrayList<>();
        for (Status s : Status.values()) {
            if (task.getStatus().canTransitionTo(s)) {
                allowed.add(s);
            }
        }
        if (allowed.isEmpty()) {
            print("Task " + task.getId() + " is " + task.getStatus() + "; its status can no longer change.");
            return;
        }

        Status target;
        if (term.isInteractive()) {
            List<MenuItem> items = new ArrayList<>();
            for (int i = 0; i < allowed.size(); i++) {
                items.add(new MenuItem(i + 1, allowed.get(i).name()));
            }
            items.add(new MenuItem(BACK, "Back"));
            int choice = term.select("New status (now " + task.getStatus() + ")", items, BACK);
            if (choice == BACK) {
                return;
            }
            target = allowed.get(choice - 1);
        } else {
            List<String> names = allowed.stream().map(Status::name).toList();
            String raw = term.readLine("New status (" + String.join(", ", names) + "): ",
                    Completer.of(names));
            target = Status.fromString(raw);
        }
        Task updated = taskService.changeStatus(userId(), task.getId(), target);
        success("Task " + updated.getId() + " is now " + updated.getStatus() + ".");
    }

    private void deleteTask() {
        Task task = pickTask("Delete which task?");
        if (!confirm("Delete task " + task.getId() + " \"" + task.getTitle() + "\"?")) {
            print("Nothing deleted.");
            return;
        }
        taskService.deleteTask(userId(), task.getId());
        success("Task " + task.getId() + " deleted.");
    }

    // --------------------------------------------------------- categories

    private void categoriesMenu() {
        print("");
        int choice = term.select("Categories", List.of(
                new MenuItem(1, "List"),
                new MenuItem(2, "Create"),
                new MenuItem(3, "Rename"),
                new MenuItem(4, "Delete"),
                new MenuItem(BACK, "Back")), BACK);
        switch (choice) {
            case 1 -> listCategories();
            case 2 -> {
                String name = term.readLine("Name: ");
                String color = blankToNull(term.readLine("Color (e.g. #3366cc, empty = default): "));
                Category c = categoryService.createCategory(userId(), name, color);
                success("Category " + c.getId() + " \"" + c.getName() + "\" created.");
            }
            case 3 -> {
                Category c = pickCategory("Rename which category?");
                String newName = term.readLine("New name [" + c.getName() + "]: ");
                categoryService.renameCategory(userId(), c.getId(), newName);
                success("Category " + c.getId() + " renamed to \"" + newName.trim() + "\".");
            }
            case 4 -> {
                Category c = pickCategory("Delete which category?");
                if (confirm("Delete category \"" + c.getName() + "\"?")) {
                    categoryService.deleteCategory(userId(), c.getId());
                    success("Category " + c.getId() + " deleted.");
                } else {
                    print("Nothing deleted.");
                }
            }
            default -> {
            }
        }
    }

    private void listCategories() {
        List<Category> categories = categoryService.getCategories(userId());
        if (categories.isEmpty()) {
            print("You have no categories yet.");
            return;
        }
        print(term.style(String.format("%-7s %-24s %s", "ID", "NAME", "COLOR"), Style.BOLD));
        for (Category c : categories) {
            print(String.format("%-7s %-24s %s", c.getId(), cut(c.getName(), 24), c.getColor()));
        }
    }

    // --------------------------------------------------------------- tags

    private void tagsMenu() {
        print("");
        int choice = term.select("Tags", List.of(
                new MenuItem(1, "List tags in use" + term.style("  (not implemented yet)", Style.DIM)),
                new MenuItem(2, "Add tag to task"),
                new MenuItem(3, "Remove tag from task"),
                new MenuItem(BACK, "Back")), BACK);
        switch (choice) {
            case 1 -> notImplemented("List tags in use", "TaskService.listTagsInUse(userId)  [FR-13]");
            case 2 -> {
                Task task = pickTask("Add a tag to which task?");
                Tag tag = new Tag(term.readLine("Tag: ", Completer.of(knownTags())));
                Set<Tag> tags = new LinkedHashSet<>(task.getTags());
                if (!tags.add(tag)) {
                    print("Task " + task.getId() + " already has tag '" + tag.name() + "'.");
                    return;
                }
                saveTags(task, tags);
            }
            case 3 -> {
                Task task = pickTask("Remove a tag from which task?");
                if (task.getTags().isEmpty()) {
                    print("Task " + task.getId() + " has no tags.");
                    return;
                }
                Tag tag = pickTag(task);
                Set<Tag> tags = new LinkedHashSet<>(task.getTags());
                if (!tags.remove(tag)) {
                    print("Task " + task.getId() + " does not have tag '" + tag.name() + "'.");
                    return;
                }
                saveTags(task, tags);
            }
            default -> {
            }
        }
    }

    private void saveTags(Task task, Set<Tag> tags) {
        taskService.updateTask(userId(), task.getId(), task.getTitle(), task.getDescription().orElse(null),
                task.getDueDate().orElse(null), task.getPriority(),
                task.getCategoryId().orElse(null), new ArrayList<>(tags));
        success("Tags of " + task.getId() + ": " + formatTags(tags, "(none)"));
    }

    private Tag pickTag(Task task) {
        List<String> names = task.getTags().stream().map(Tag::name).sorted().toList();
        if (term.isInteractive()) {
            List<MenuItem> items = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) {
                items.add(new MenuItem(i + 1, names.get(i)));
            }
            items.add(new MenuItem(BACK, "Back"));
            int choice = term.select("Remove which tag?", items, BACK);
            if (choice == BACK) {
                throw new InputCancelledException();
            }
            return new Tag(names.get(choice - 1));
        }
        return new Tag(term.readLine("Tag: ", Completer.of(names)));
    }

    // ---------------------------------------------------------- reminders

    /**
     * Prints the reminder list (UC-06). Overdue tasks are marked with "!".
     *
     * @param onDemand {@code true} when chosen from the menu; then an empty
     *                 list is reported. After login an empty list prints
     *                 nothing (UC-06 flow 2a).
     */
    private void showReminders(boolean onDemand) {
        List<Task> reminders = reminderService.getReminders(userId());
        if (reminders.isEmpty()) {
            if (onDemand) {
                print("No task is overdue or due within the next 24 hours.");
            }
            return;
        }
        print("");
        print(term.style("Reminders - overdue (!) or due within 24 hours:", Style.BOLD));
        for (Task t : reminders) {
            boolean overdue = reminderService.isOverdue(t);
            String row = String.format("  %s %-7s %-32s due %s  [%s]", overdue ? "!" : " ",
                    t.getId(), cut(t.getTitle(), 32), t.getDueDate().orElseThrow(), t.getPriority());
            print(overdue ? term.style(row, Style.RED) : row);
        }
    }

    // --------------------------------------------------------------- help

    private void showHelp() {
        print("");
        print(term.style("HELP", Style.BOLD));
        print(LINE);
        print(" 1  List tasks       all your tasks as a table; '!' = overdue");
        print(" 2  Create task      only the title is required");
        print(" 3  Show task        all details of one task");
        print(" 4  Update task      edit details, change status, or mark as done");
        print("                     status flow: TODO -> IN_PROGRESS -> DONE, CANCELLED from both");
        print(" 5  Delete task      asks for confirmation first");
        print(" 6  Search / filter  by keyword, status, priority, category, due date");
        print(" 7  Categories       list, create, rename, delete");
        print(" 8  Tags             add or remove tags on a task");
        print(" 9  Statistics       tasks per status, overdue count, completion rate");
        print("10  Reminders        tasks overdue or due within 24 hours");
        print("11  Log out");
        print(LINE);
        print("Dates use the format YYYY-MM-DD. Priorities: LOW, MEDIUM, HIGH, URGENT.");
        print("When editing, press Enter to keep a value or type '-' to clear it.");
        if (term.isInteractive()) {
            print("Keys: Up/Down move in menus and recall earlier input, Enter selects,");
            print("      number keys jump to a menu entry, Tab completes ids, categories and tags,");
            print("      Esc or Ctrl+C cancels and goes back, Ctrl+D quits.");
        } else {
            print("Tip: run in a Linux/macOS terminal for arrow-key menus and Tab completion.");
        }
    }

    // ------------------------------------------------------------ pickers

    /** Lets the user choose one of their tasks; Esc / Back cancels. */
    private Task pickTask(String title) {
        List<Task> tasks = ownTasks();
        if (tasks.isEmpty()) {
            throw new ValidationException("You have no tasks yet. Choose 2 to create one.");
        }
        if (term.isInteractive()) {
            List<MenuItem> items = new ArrayList<>();
            for (int i = 0; i < tasks.size(); i++) {
                Task t = tasks.get(i);
                String label = String.format("%-7s %-30s %-10s %s", t.getId(), cut(t.getTitle(), 30),
                        t.getDueDate().map(LocalDate::toString).orElse("-"), t.getStatus());
                items.add(new MenuItem(i + 1, isOverdue(t) ? term.style(label + " !", Style.RED) : label));
            }
            items.add(new MenuItem(BACK, "Back"));
            int choice = term.select(title, items, BACK);
            if (choice == BACK) {
                throw new InputCancelledException();
            }
            return tasks.get(choice - 1);
        }

        String raw = term.readLine("Task id (e.g. " + tasks.get(0).getId() + "): ", () -> tasks.stream()
                .map(t -> new Completer.Candidate(t.getId(), t.getTitle())).toList());
        return tasks.stream().filter(t -> t.getId().equalsIgnoreCase(raw)).findFirst()
                .orElseThrow(() -> new ValidationException("Task not found: '" + raw
                        + "'. Enter a task id such as " + tasks.get(0).getId()
                        + " (choose 1 to list your tasks)."));
    }

    private Category pickCategory(String title) {
        List<Category> categories = categoryService.getCategories(userId());
        if (categories.isEmpty()) {
            throw new ValidationException("You have no categories yet.");
        }
        if (term.isInteractive()) {
            List<MenuItem> items = new ArrayList<>();
            for (int i = 0; i < categories.size(); i++) {
                items.add(new MenuItem(i + 1, categories.get(i).getName()));
            }
            items.add(new MenuItem(BACK, "Back"));
            int choice = term.select(title, items, BACK);
            if (choice == BACK) {
                throw new InputCancelledException();
            }
            return categories.get(choice - 1);
        }
        String raw = term.readLine("Category (name or id): ", categoryCompleter(categories));
        return findCategory(categories, raw);
    }

    /**
     * Chooses the category of a task.
     *
     * @param current category id to keep / highlight, or {@code null}
     * @param editing {@code true} when updating (empty input keeps {@code current})
     * @return the chosen category id, or {@code null} for none
     */
    private String chooseCategory(String current, boolean editing) {
        List<Category> categories = categoryService.getCategories(userId());
        if (term.isInteractive()) {
            if (categories.isEmpty()) {
                return null; // nothing to choose
            }
            List<MenuItem> items = new ArrayList<>();
            int initial = BACK;
            for (int i = 0; i < categories.size(); i++) {
                items.add(new MenuItem(i + 1, categories.get(i).getName()));
                if (categories.get(i).getId().equals(current)) {
                    initial = i + 1;
                }
            }
            items.add(new MenuItem(BACK, "(none)"));
            int choice = term.select("Category", items, -1, initial);
            return choice == BACK ? null : categories.get(choice - 1).getId();
        }

        String currentName = current == null ? "-" : categoryNames().getOrDefault(current, current);
        String prompt = editing ? "Category [" + currentName + "]: " : "Category (empty = none): ";
        while (true) {
            String raw = term.readLine(prompt, categoryCompleter(categories));
            if (raw.isEmpty()) {
                return editing ? current : null;
            }
            if (raw.equals("-")) {
                return null;
            }
            try {
                return findCategory(categories, raw).getId();
            } catch (ValidationException e) {
                error(e.getMessage());
            }
        }
    }

    private Priority choosePriority(Priority current) {
        if (term.isInteractive()) {
            List<MenuItem> items = new ArrayList<>();
            for (Priority p : Priority.values()) {
                items.add(new MenuItem(p.ordinal() + 1, p.name()));
            }
            int choice = term.select("Priority", items, -1, current.ordinal() + 1);
            return Priority.values()[choice - 1];
        }
        List<String> names = List.of("LOW", "MEDIUM", "HIGH", "URGENT");
        while (true) {
            String raw = term.readLine("Priority (LOW/MEDIUM/HIGH/URGENT) [" + current + "]: ",
                    Completer.of(names));
            if (raw.isEmpty()) {
                return current;
            }
            try {
                return Priority.fromString(raw);
            } catch (ValidationException e) {
                error(e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------ helpers

    /** Runs one menu action and turns any error into a message (NFR-07). */
    private void safely(Runnable action) {
        try {
            action.run();
        } catch (NoSuchElementException endOfInput) {
            throw endOfInput;
        } catch (InputCancelledException cancelled) {
            print(term.style("(cancelled)", Style.DIM));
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
            error(e.getMessage());
        } else if (e instanceof StorageException) {
            error("could not save your data (" + e.getMessage()
                    + "). Check that the data folder is writable and try again.");
        } else {
            error("unexpected problem: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " - " + e.getMessage()));
        }
    }

    private void notImplemented(String feature, String needed) {
        print("");
        print(term.style("[" + feature + "] is not implemented yet.", Style.YELLOW));
        print("  Needed: " + needed);
    }

    private void print(String text) {
        term.println(text);
    }

    private void field(String label, String value) {
        print(String.format("%-13s %s", label, value));
    }

    private void success(String message) {
        print(term.style(">> ", Style.GREEN) + message);
    }

    private void error(String message) {
        print(term.style("Error: ", Style.RED) + message);
    }

    private String escHint() {
        return term.isInteractive() ? term.style("   (Esc cancels)", Style.DIM) : "";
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

    private List<Task> ownTasks() {
        List<Task> tasks = new ArrayList<>(taskService.getTasks(userId()));
        tasks.sort(Comparator.comparing(Task::getId));
        return tasks;
    }

    private boolean confirm(String question) {
        String answer = term.readLine(question + " (y/N): ");
        return answer.equalsIgnoreCase("y") || answer.equalsIgnoreCase("yes");
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }

    private Category findCategory(List<Category> categories, String nameOrId) {
        String key = nameOrId.trim();
        return categories.stream()
                .filter(c -> c.getId().equalsIgnoreCase(key) || c.getName().equalsIgnoreCase(key))
                .findFirst()
                .orElseThrow(() -> new ValidationException("unknown category '" + key + "'. Existing: "
                        + (categories.isEmpty() ? "(none - create one in menu 7)"
                                : categories.stream().map(Category::getName).collect(Collectors.joining(", ")))
                        + ". Leave empty for none."));
    }

    private static Completer categoryCompleter(List<Category> categories) {
        return () -> categories.stream().map(c -> new Completer.Candidate(c.getName(), c.getId())).toList();
    }

    private Map<String, String> categoryNames() {
        Map<String, String> names = new HashMap<>();
        for (Category c : categoryService.getCategories(userId())) {
            names.put(c.getId(), c.getName());
        }
        return names;
    }

    /** Tag names on the user's tasks, offered by Tab completion. */
    private Set<String> knownTags() {
        Set<String> names = new TreeSet<>();
        for (Task t : taskService.getTasks(userId())) {
            for (Tag tag : t.getTags()) {
                names.add(tag.name());
            }
        }
        return names;
    }

    /** Empty input returns {@code whenEmpty}; '-' returns an empty list. */
    private List<Tag> readTags(String prompt, List<Tag> whenEmpty) {
        while (true) {
            String raw = term.readLine(prompt, Completer.of(knownTags()));
            if (raw.isEmpty()) {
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
                error(e.getMessage());
            }
        }
    }

    /**
     * Reads a date; re-asks until the format is valid.
     *
     * @param current   value returned for empty input
     * @param allowDash {@code true} if '-' clears the date
     */
    private LocalDate readDate(String prompt, LocalDate current, boolean allowDash) {
        while (true) {
            String raw = term.readLine(prompt);
            if (raw.isEmpty()) {
                return current;
            }
            if (allowDash && raw.equals("-")) {
                return null;
            }
            try {
                return LocalDate.parse(raw);
            } catch (DateTimeParseException e) {
                error("Invalid date format '" + raw + "'. Expected YYYY-MM-DD, e.g. "
                        + LocalDate.now().plusDays(7) + ".");
            }
        }
    }

    private boolean isOverdue(Task task) {
        return !task.getStatus().isTerminal() && reminderService.isOverdue(task);
    }

    private void printTable(List<Task> tasks) {
        Map<String, String> categoryNames = categoryNames();
        String format = "%-1s %-7s %-26s %-10s %-8s %-11s %-12s %s";
        print(term.style(String.format(format, "", "ID", "TITLE", "DUE", "PRIORITY", "STATUS",
                "CATEGORY", "TAGS"), Style.BOLD));
        print(LINE);
        for (Task t : tasks) {
            boolean overdue = isOverdue(t);
            String row = String.format(format,
                    overdue ? "!" : "",
                    t.getId(),
                    cut(t.getTitle(), 26),
                    t.getDueDate().map(LocalDate::toString).orElse("-"),
                    t.getPriority(),
                    t.getStatus(),
                    cut(t.getCategoryId().map(id -> categoryNames.getOrDefault(id, id)).orElse("-"), 12),
                    formatTags(t.getTags(), "-"));
            if (overdue) {
                row = term.style(row, Style.RED);
            } else if (t.getStatus().isTerminal()) {
                row = term.style(row, Style.DIM);
            }
            print(row);
        }
        print(LINE);
        print(tasks.size() + (tasks.size() == 1 ? " task" : " tasks"));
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
