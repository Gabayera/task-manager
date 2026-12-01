package com.taskmanager;

import com.taskmanager.exception.StorageException;
import com.taskmanager.persistence.CategoryRepository;
import com.taskmanager.persistence.FileCategoryRepository;
import com.taskmanager.persistence.FileTaskRepository;
import com.taskmanager.persistence.FileUserRepository;
import com.taskmanager.persistence.TaskRepository;
import com.taskmanager.persistence.UserRepository;
import com.taskmanager.presentation.ConsoleUI;
import com.taskmanager.service.AuthService;
import com.taskmanager.service.CategoryService;
import com.taskmanager.service.ReminderService;
import com.taskmanager.service.TaskService;
import com.taskmanager.util.ConsoleIO;

import java.nio.file.Path;

/**
 * Entry point and composition root of the Task Manager.
 *
 * <p>This is the only class that knows both the repository interfaces and
 * their file-based implementations (architecture.md, Section 4.2). It builds
 * the objects, wires them together and starts the console UI.</p>
 *
 * <p>Usage: {@code java -cp out/main com.taskmanager.Main [data-directory]}.
 * The data directory defaults to {@code ./data} and is created if needed.</p>
 */
public final class Main {

    private Main() {
    }

    /**
     * Starts the application.
     *
     * @param args optional first argument: path of the data directory
     */
    public static void main(String[] args) {
        Path dataDir = Path.of(args.length > 0 ? args[0] : "data");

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

        ConsoleIO io = new ConsoleIO(System.in, System.out);
        new ConsoleUI(io, authService, taskService, categoryService, reminderService).run();
    }
}
