package com.taskmanager.service;

import com.taskmanager.domain.Priority;
import com.taskmanager.domain.Status;
import com.taskmanager.domain.Tag;
import com.taskmanager.domain.Task;
import com.taskmanager.exception.ValidationException;
import com.taskmanager.persistence.CategoryRepository;
import com.taskmanager.persistence.TaskRepository;

import java.time.LocalDate;
import java.util.List;

public class TaskService {
    private final TaskRepository taskRepository;
    private final CategoryRepository categoryRepository;

    public TaskService(TaskRepository taskRepository, CategoryRepository categoryRepository) {
        this.taskRepository = taskRepository;
        this.categoryRepository = categoryRepository;
    }

    public List<Task> getTasks(String userId) {
        return taskRepository.findAllByUserId(userId);
    }

    /**
     * Returns the task with {@code taskId} if it belongs to {@code userId}.
     * A task that exists but belongs to another user is reported exactly like
     * a missing task ("Task not found"), so callers cannot probe other users'
     * ids.
     *
     * @param userId id of the logged-in user
     * @param taskId id of the task to fetch
     * @return the owned task
     * @throws ValidationException if an argument is blank or the task is not
     *                             owned by {@code userId}
     */
    public Task getTask(String userId, String taskId) {
        if (userId == null || userId.isBlank()) {
            throw new ValidationException("userId", "userId must not be blank");
        }
        if (taskId == null || taskId.isBlank()) {
            throw new ValidationException("taskId", "taskId must not be blank");
        }
        return taskRepository.findById(taskId)
                .filter(task -> task.getUserId().equals(userId))
                .orElseThrow(() -> new ValidationException("Task not found: " + taskId));
    }

    public Task createTask(String userId, String title, String description, LocalDate dueDate,
                           Priority priority, String categoryId, List<Tag> tags) {

        validateCategory(userId, categoryId);

        // Ids come from the repository's persistent counter: unique across all
        // users and never reused after a delete (Rule 6.3.4).
        String newId = taskRepository.nextId();

        Task.Builder builder = Task.builder(newId, userId, title)
                .description(description)
                .dueDate(dueDate)
                .priority(priority)
                .categoryId(categoryId);

        if (tags != null) {
            for (Tag tag : tags) {
                builder.addTag(tag);
            }
        }

        Task task = builder.build();
        taskRepository.save(task);
        return task;
    }

   public Task updateTask(String userId, String taskId, String title, String description,
                           LocalDate dueDate, Priority priority, String categoryId, List<Tag> tags) {

        Task task = getTask(userId, taskId);
        validateCategory(userId, categoryId);

        // Build the update on a copy: if any rule fails, the original task stays unchanged.
        Task.Builder builder = Task.builder(task.getId(), task.getUserId(),
                        (title != null && !title.isBlank()) ? title : task.getTitle())
                .createdAt(task.getCreatedAt())
                .status(task.getStatus())
                .description(description)
                .dueDate(dueDate)
                .priority(priority)
                .categoryId(categoryId);
        task.getCompletedAt().ifPresent(builder::completedAt);
        if (tags != null) {
            for (Tag tag : tags) {
                builder.addTag(tag);
            }
        }

        Task updated = builder.build();
        taskRepository.save(updated);
        return updated;
    }
    
    public void deleteTask(String userId, String taskId) {
        Task task = getTask(userId, taskId);
        taskRepository.delete(task.getId());
    }

    public Task changeStatus(String userId, String taskId, Status newStatus) {
        Task task = getTask(userId, taskId);
        task.changeStatus(newStatus); // Throws ValidationException if illegal transition
        taskRepository.save(task);
        return task;
    }

    public Task markAsDone(String userId, String taskId) {
        return changeStatus(userId, taskId, Status.DONE);
    }

    private void validateCategory(String userId, String categoryId) {
        if (categoryId != null && !categoryId.isBlank()) {
            boolean exists = categoryRepository.findAllByUserId(userId).stream()
                    .anyMatch(c -> c.getId().equals(categoryId));
            if (!exists) {
                throw new ValidationException("Category not found or does not belong to you");
            }
        }
    }
}