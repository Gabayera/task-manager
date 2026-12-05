package com.taskmanager;

import com.taskmanager.exception.StorageException;
import com.taskmanager.persistence.CategoryRepository;
import com.taskmanager.persistence.FileCategoryRepository;
import com.taskmanager.persistence.FileTaskRepository;
import com.taskmanager.persistence.FileUserRepository;
import com.taskmanager.persistence.TaskRepository;
import com.taskmanager.persistence.UserRepository;
import com.taskmanager.presentation.ConsoleUI;
import com.taskmanager.presentation.LineTerminal;
import com.taskmanager.presentation.RawTerminal;
import com.taskmanager.presentation.Terminal;
import com.taskmanager.service.AuthService;
import com.taskmanager.service.CategoryService;
import com.taskmanager.service.ReminderService;
import com.taskmanager.service.TaskService;

import java.nio.file.Path;

/**
 * Entry point and composition root of the Task Manager.
 *
 * <p>This is the only class that knows both the repository interfaces and
 * their file-based implementations (architecture.md, Section 4.2). It builds
 * the objects, wires them together and starts the console UI.</p>
 *
 * <p>Usage: {@code java -cp out/main com.taskmanager.Main [--plain] [data-directory]}.
 * The data directory defaults to {@code ./data} and is created if needed.
 * In a Linux/macOS terminal the interactive mode (arrow keys, Tab completion)
 * is used; {@code --plain} forces the simple line-by-line mode.</p>
 */
public final class Main {

    private Main() {
    }

    /**
     * Starts the application.
     *
     * @param args {@code [--plain] [data-directory]}
     */
    public static void main(String[] args) {
        boolean plain = false;
        String dir = "data";
        for (String arg : args) {
            if (arg.equals("--plain")) {
                plain = true;
            } else if (arg.equals("--help") || arg.equals("-h")) {
                System.out.println("Usage: run.sh [--plain] [data-directory]   (default: ./data)");
                System.out.println("  --plain   simple line mode (no arrow keys / Tab completion)");
                return;
            } else {
                dir = arg;
            }
        }
        Path dataDir = Path.of(dir);

        UserRepository users;
        TaskRepository tasks;
        CategoryRepository categories;
        try {
            users = new FileUserRepository(dataDir.resolve("users.dat"));
            tasks = new FileTaskRepository(dataDir.resolve("tasks.dat"));
            categories = new FileCategoryRepository(dataDir.resolve("categories.dat"));
        } catch (StorageException e) {
            System.err.println("Cannot load data from '" + dataDir.toAbsolutePath() + "': "
                    + e.getMessage());
            System.exit(1);
            return;
        }

        AuthService authService = new AuthService(users);
        TaskService taskService = new TaskService(tasks, categories);
        CategoryService categoryService = new CategoryService(categories);
        ReminderService reminderService = new ReminderService(tasks);

        Terminal terminal = plain ? null : RawTerminal.tryCreate().orElse(null);
        if (terminal == null) {
            terminal = new LineTerminal(System.in, System.out);
        }
        try {
            new ConsoleUI(terminal, authService, taskService, categoryService, reminderService).run();
        } finally {
            terminal.close();
        }
    }
}
