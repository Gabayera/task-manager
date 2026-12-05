package com.taskmanager.persistence;

import com.taskmanager.domain.Task;

import java.util.List;
import java.util.Optional;

public interface TaskRepository {
    List<Task> findAllByUserId(String userId);

    Optional<Task> findById(String id);

    void save(Task task);

    void delete(String id);

    /**
     * Returns a new, never used id and advances the persistent id counter
     * (stored in the file header on the next save; Rule 6.3.4).
     *
     * @return the new id
     */
    String nextId();
}